package me.skywars2.game.world.chess.fairplay;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

final class UciStockfish implements AutoCloseable {
    static final Pattern UCI_MOVE = Pattern.compile("[a-h][1-8][a-h][1-8][qrbn]?");
    static final int SHALLOW_DEPTH = 5;
    static final int MIN_DEEP_DEPTH = 10;
    private static final int MAX_DEPTH = 14;
    private static final int MULTI_PV = 3;
    private static final Duration STARTUP = Duration.ofSeconds(3);
    private static final Duration SEARCH = Duration.ofMillis(1200);
    private static final String END_OF_OUTPUT = "";

    record Variation(String move, int centipawns, boolean mate, boolean bounded) {}
    record Iteration(int depth, List<Variation> variations) {}
    record Search(String engine, Iteration shallow, Iteration previous, Iteration deep) {}

    private final Process process;
    private final BufferedWriter input;
    private final ArrayBlockingQueue<String> output = new ArrayBlockingQueue<>(128);
    private final Thread reader;
    private String engine;

    private UciStockfish(Process process) {
        this.process = process;
        input = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.US_ASCII));
        reader = ChessFairPlay.workerThread(this::readOutput, "skywars2-chess-uci-output");
        reader.start();
    }

    static UciStockfish start(String executable, BooleanSupplier cancelled)
            throws IOException, InterruptedException {
        var command = new ArrayList<String>();
        var nice = Path.of("/usr/bin/nice");
        if (System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("linux")
                && Files.isExecutable(nice)) {
            command.addAll(List.of(nice.toString(), "-n", "15"));
        }
        command.add(executable);
        var engine = new UciStockfish(new ProcessBuilder(command)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start());
        boolean ready = false;
        try {
            engine.handshake(cancelled);
            ready = true;
            return engine;
        } finally {
            if (!ready) {
                engine.close();
            }
        }
    }

    private void handshake(BooleanSupplier cancelled) throws IOException, InterruptedException {
        long deadline = deadline(STARTUP);
        send("uci");
        for (String line = receive(deadline, cancelled); !line.equals("uciok"); line = receive(deadline, cancelled)) {
            if (line.startsWith("id name Stockfish ")) {
                engine = line.substring("id name ".length());
            }
        }
        if (engine == null) {
            throw new IOException("UCI executable did not identify itself as Stockfish");
        }
        send("setoption name Threads value 1");
        send("setoption name Hash value 8");
        send("setoption name MultiPV value " + MULTI_PV);
        send("setoption name Ponder value false");
        send("setoption name SyzygyProbeLimit value 0");
        awaitReady(deadline, cancelled);
    }

    Search search(String fen, BooleanSupplier cancelled) throws IOException, InterruptedException {
        long deadline = deadline(SEARCH);
        send("ucinewgame");
        awaitReady(deadline, cancelled);
        send("position fen " + fen);
        send("go nodes 140000 movetime 450 depth " + MAX_DEPTH);
        var transcript = new Transcript();
        for (;;) {
            String line = receive(deadline, cancelled);
            if (line.startsWith("bestmove ")) {
                return transcript.result(engine, line);
            }
            transcript.accept(line);
        }
    }

    private void awaitReady(long deadline, BooleanSupplier cancelled) throws IOException, InterruptedException {
        send("isready");
        while (!receive(deadline, cancelled).equals("readyok")) {
            // UCI can send informational messages before replying.
        }
    }

    private void send(String line) throws IOException {
        input.write(line);
        input.newLine();
        input.flush();
    }

    private String receive(long deadline, BooleanSupplier cancelled) throws IOException, InterruptedException {
        for (;;) {
            if (cancelled.getAsBoolean()) {
                throw new CancellationException();
            }
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                throw new IOException("Stockfish response timed out");
            }
            String line = output.poll(Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(50)), TimeUnit.NANOSECONDS);
            if (line == null) {
                continue;
            }
            if (line.equals(END_OF_OUTPUT)) {
                throw new IOException("Stockfish output closed");
            }
            return line;
        }
    }

    private void readOutput() {
        try (var stream = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line = stream.readLine(); line != null; line = stream.readLine()) {
                if (!line.isBlank() && !output.offer(line.strip())) {
                    // Discard the whole search instead of losing individual MultiPV lines.
                    break;
                }
            }
        } catch (IOException ignored) {
            // The search thread handles EOF and process disposal.
        } finally {
            if (!output.offer(END_OF_OUTPUT)) {
                output.clear();
                output.offer(END_OF_OUTPUT);
            }
        }
    }

    private static long deadline(Duration budget) {
        return System.nanoTime() + budget.toNanos();
    }

    @Override
    public void close() {
        // Any partial response belongs to this process. A cancelled search starts a fresh process next time.
        process.destroyForcibly();
        reader.interrupt();
    }

    static final class Transcript {
        private final Variation[][] lines = new Variation[MAX_DEPTH + 1][MULTI_PV];

        void accept(String line) {
            if (!line.startsWith("info depth ")) {
                return;
            }
            String[] tokens = line.split("\\s+");
            int rank = find(tokens, "multipv");
            int score = find(tokens, "score");
            int pv = find(tokens, "pv");
            if (rank < 0 || score < 0 || pv < 0 || score + 2 >= pv || pv + 1 == tokens.length) {
                return;
            }
            String move = tokens[pv + 1];
            String scoreType = tokens[score + 1];
            if (!UCI_MOVE.matcher(move).matches() || (!scoreType.equals("cp") && !scoreType.equals("mate"))) {
                return;
            }
            try {
                int depth = Integer.parseInt(tokens[2]);
                int index = Integer.parseInt(tokens[rank + 1]) - 1;
                int value = Integer.parseInt(tokens[score + 2]);
                if (depth < 1 || depth > MAX_DEPTH || index < 0 || index >= MULTI_PV || value < -100_000 || value > 100_000) {
                    return;
                }
                boolean bounded = tokens[score + 3].equals("upperbound") || tokens[score + 3].equals("lowerbound");
                lines[depth][index] = new Variation(move, value, scoreType.equals("mate"), bounded);
            } catch (NumberFormatException ignored) {
                // Incomplete or non-numeric engine output supplies no usable variation.
            }
        }

        Search result(String engine, String bestMoveLine) {
            String[] tokens = bestMoveLine.split("\\s+");
            if (tokens.length < 2) {
                return null;
            }
            Iteration shallow = iteration(SHALLOW_DEPTH);
            for (int depth = MAX_DEPTH; depth >= MIN_DEEP_DEPTH; depth--) {
                Iteration deep = iteration(depth);
                if (deep == null) {
                    continue;
                }
                Iteration previous = iteration(depth - 1);
                return shallow == null || previous == null || !deep.variations().getFirst().move().equals(tokens[1])
                        ? null : new Search(engine, shallow, previous, deep);
            }
            return null;
        }

        private Iteration iteration(int depth) {
            Variation[] variations = lines[depth];
            if (Arrays.stream(variations).anyMatch(variation -> variation == null || variation.bounded())) {
                return null;
            }
            var moves = Arrays.stream(variations).map(Variation::move).distinct().count();
            return moves != MULTI_PV ? null : new Iteration(depth, List.copyOf(Arrays.asList(variations)));
        }

        private static int find(String[] tokens, String value) {
            for (int index = 3; index + 1 < tokens.length; index++) {
                if (tokens[index].equals(value)) {
                    return index;
                }
            }
            return -1;
        }
    }
}
