package me.skywars2.game.world.chess.fairplay;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/** Asynchronous, optional analysis of legal moves received from the chess game. */
public final class ChessFairPlay implements AutoCloseable {
    private static final int MAX_PENDING = 24;
    private static final long MAX_QUEUE_AGE = Duration.ofSeconds(15).toNanos();
    private static final long ENGINE_RETRY_DELAY = Duration.ofSeconds(30).toNanos();
    private static final Pattern FEN = Pattern.compile(
            "[prnbqkPRNBQK1-8]+(?:/[prnbqkPRNBQK1-8]+){7} [wb] (?:-|K?Q?k?q?) (?:-|[a-h][36]) [0-9]{1,4} [1-9][0-9]{0,3}");

    public enum Status {
        UNAVAILABLE, INVALID_SAMPLE, SKIPPED, QUEUE_FULL, CANCELLED, ANALYZED, REVIEW, HIGH_SUSPICION
    }

    /** The caller supplies authoritative chess state before an accepted move. */
    public record MoveSample(UUID gameId, UUID playerId, String fenBefore, String uciMove,
                             int legalMoveCount, boolean inCheck, long thinkNanos) {
        public MoveSample {
            Objects.requireNonNull(gameId);
            Objects.requireNonNull(playerId);
            Objects.requireNonNull(fenBefore);
            Objects.requireNonNull(uciMove);
        }
    }

    public record Decision(UUID gameId, String fenBefore, String played, String preferred, String secondChoice,
                           String shallowChoice, String engine, int shallowDepth, int deepDepth, int bestCentipawns,
                           int secondCentipawns, Integer centipawnLoss, long thinkNanos) {
        public boolean aligned() {
            return played.equals(preferred);
        }
    }

    public record Evidence(int qualifyingDecisions, int engineMatches, int qualifyingGames, List<Decision> decisions) {
        private static final Evidence EMPTY = new Evidence(0, 0, 0, List.of());

        public Evidence {
            decisions = List.copyOf(decisions);
        }
    }

    public record Assessment(Status status, String detail, Evidence gameEvidence, Evidence evidence) {
        private static Assessment withoutEvidence(Status status, String detail) {
            return new Assessment(status, detail, Evidence.EMPTY, Evidence.EMPTY);
        }
    }

    private record Position(String key, int ply, int pieceCount) {
        static Position decode(String fen) {
            if (fen.length() > 100 || !FEN.matcher(fen).matches()) {
                return null;
            }
            String[] fields = fen.split(" ");
            if (fields[2].isEmpty()) {
                return null;
            }
            int pieces = 0;
            int width = 0;
            for (int index = 0; index < fields[0].length(); index++) {
                char square = fields[0].charAt(index);
                if (square == '/') {
                    if (width != 8) {
                        return null;
                    }
                    width = 0;
                } else if (square >= '1' && square <= '8') {
                    width += square - '0';
                } else {
                    width++;
                    pieces++;
                }
            }
            if (width != 8) {
                return null;
            }
            int ply = 2 * (Integer.parseInt(fields[5]) - 1) + (fields[1].equals("b") ? 1 : 0);
            String key = fields[0] + " " + fields[1] + " " + fields[2] + " -";
            return new Position(key, ply, pieces);
        }
    }

    private record Task(MoveSample sample, Position position, long submitted,
                        CompletableFuture<Assessment> result) {
        boolean cancelled() {
            return result.isDone();
        }
    }

    private final String executable;
    private final String bookPath;
    private final Object lock = new Object();
    private final ArrayDeque<Task> pending = new ArrayDeque<>();
    private final FairPlayHistory history = new FairPlayHistory();
    private Thread worker;
    private Task active;
    private boolean closed;

    private ChessFairPlay(String executable, String bookPath) {
        this.executable = executable;
        this.bookPath = bookPath;
    }

    public static ChessFairPlay configured() {
        String executable = System.getProperty("skywars2.chess.stockfish", "");
        if (executable.isBlank()) {
            executable = System.getenv().getOrDefault("SKYWARS2_CHESS_STOCKFISH", "");
        }
        if (executable.isBlank()) {
            executable = installedExecutable();
        }
        return new ChessFairPlay(executable.strip(), System.getProperty("skywars2.chess.openingBook", "").strip());
    }

    private static String installedExecutable() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String binary;
        if (os.startsWith("windows")) {
            binary = "stockfish.exe";
        } else if (os.equals("linux")) {
            binary = "stockfish";
        } else {
            return "";
        }
        Path path = Path.of("runtime", "chess", binary).toAbsolutePath();
        return Files.isRegularFile(path) && Files.isExecutable(path) ? path.toString() : "";
    }

    public CompletableFuture<Assessment> submit(MoveSample sample) {
        Objects.requireNonNull(sample);
        if (executable.isEmpty()) {
            return immediate(Status.UNAVAILABLE, "Stockfish has no configured executable");
        }
        if (sample.thinkNanos() < 0 || sample.legalMoveCount() < 1 || sample.legalMoveCount() > 218
                || !UciStockfish.UCI_MOVE.matcher(sample.uciMove()).matches()) {
            return immediate(Status.INVALID_SAMPLE, "Invalid move sample");
        }
        Position position = Position.decode(sample.fenBefore());
        if (position == null) {
            return immediate(Status.INVALID_SAMPLE, "Invalid position");
        }
        if (position.ply() < 24 || position.pieceCount() <= 10 || sample.legalMoveCount() < 12 || sample.inCheck()) {
            return immediate(Status.SKIPPED, "Early, sparse or constrained position");
        }
        synchronized (lock) {
            if (closed) {
                return immediate(Status.CANCELLED, "Analysis has shut down");
            }
            if (pending.size() >= MAX_PENDING) {
                return immediate(Status.QUEUE_FULL, "Analysis queue is full");
            }
            var result = new CompletableFuture<Assessment>();
            pending.addLast(new Task(sample, position, System.nanoTime(), result));
            if (worker == null) {
                worker = workerThread(this::run, "skywars2-chess-analysis");
                worker.start();
            }
            lock.notifyAll();
            return result;
        }
    }

    private static CompletableFuture<Assessment> immediate(Status status, String description) {
        return CompletableFuture.completedFuture(Assessment.withoutEvidence(status, description));
    }

    static Thread workerThread(Runnable task, String name) {
        var thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    }

    public void cancelGame(UUID gameId) {
        List<Task> cancelled = new ArrayList<>();
        synchronized (lock) {
            pending.removeIf(task -> {
                if (!task.sample().gameId().equals(gameId)) {
                    return false;
                }
                cancelled.add(task);
                return true;
            });
            if (active != null && active.sample().gameId().equals(gameId)) {
                cancelled.add(active);
                active = null;
            }
            history.forget(gameId);
        }
        cancel(cancelled, "Game cancelled");
    }

    @Override
    public void close() {
        List<Task> cancelled;
        synchronized (lock) {
            if (closed) {
                return;
            }
            closed = true;
            cancelled = new ArrayList<>(pending);
            pending.clear();
            if (active != null) {
                cancelled.add(active);
                active = null;
            }
            if (worker != null) {
                worker.interrupt();
            }
        }
        cancel(cancelled, "Analysis has shut down");
    }

    private static void cancel(List<Task> tasks, String detail) {
        var assessment = Assessment.withoutEvidence(Status.CANCELLED, detail);
        for (Task task : tasks) {
            task.result().complete(assessment);
        }
    }

    private Task nextTask() throws InterruptedException {
        synchronized (lock) {
            while (pending.isEmpty() && !closed) {
                lock.wait();
            }
            if (closed) {
                return null;
            }
            active = pending.removeFirst();
            return active;
        }
    }

    private void run() {
        UciStockfish engine = null;
        long retryAt = 0;
        String disabledReason = null;
        try {
            OpeningPositions book;
            try {
                book = OpeningPositions.load(bookPath);
            } catch (IOException | RuntimeException failure) {
                book = null;
                disabledReason = "Opening position data could not be loaded";
            }
            for (Task task = nextTask(); task != null; task = nextTask()) {
                if (task.cancelled()) {
                    continue;
                }
                Assessment result;
                if (book == null) {
                    result = Assessment.withoutEvidence(Status.UNAVAILABLE, disabledReason);
                } else if (System.nanoTime() - task.submitted() > MAX_QUEUE_AGE) {
                    result = Assessment.withoutEvidence(Status.QUEUE_FULL, "Analysis sample expired in the queue");
                } else if (book.contains(task.position().key())) {
                    result = Assessment.withoutEvidence(Status.SKIPPED, "Recorded opening position");
                } else if (!eligible(task)) {
                    result = Assessment.withoutEvidence(Status.SKIPPED, "Repeated or adjacent position");
                } else if (retryAt != 0 && retryAt - System.nanoTime() > 0) {
                    result = Assessment.withoutEvidence(Status.UNAVAILABLE, "Stockfish is awaiting a retry");
                } else {
                    try {
                        if (engine == null) {
                            engine = UciStockfish.start(executable, task::cancelled);
                        }
                        var decision = FairPlayHistory.decision(task.sample(),
                                engine.search(task.sample().fenBefore(), task::cancelled));
                        result = assess(task, decision);
                    } catch (CancellationException failure) {
                        if (engine != null) {
                            engine.close();
                            engine = null;
                        }
                        result = Assessment.withoutEvidence(Status.CANCELLED, "Analysis sample cancelled");
                    } catch (IOException | RuntimeException failure) {
                        if (engine != null) {
                            engine.close();
                            engine = null;
                        }
                        retryAt = System.nanoTime() + ENGINE_RETRY_DELAY;
                        result = Assessment.withoutEvidence(Status.UNAVAILABLE, "Stockfish did not complete analysis");
                    }
                }
                complete(task, result);
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } finally {
            if (engine != null) {
                engine.close();
            }
        }
    }

    private boolean eligible(Task task) {
        synchronized (lock) {
            return task == active && !task.cancelled()
                    && history.eligible(task.sample(), task.position().key(), task.position().ply());
        }
    }

    private Assessment assess(Task task, Decision decision) {
        synchronized (lock) {
            if (task != active || task.cancelled()) {
                return Assessment.withoutEvidence(Status.CANCELLED, "Analysis sample cancelled");
            }
            if (decision == null) {
                return Assessment.withoutEvidence(Status.SKIPPED, "No stable, distinct deep engine preference");
            }
            return history.record(task.sample(), task.position().key(), task.position().ply(), decision);
        }
    }

    private void complete(Task task, Assessment result) {
        synchronized (lock) {
            if (task != active) {
                return;
            }
            active = null;
        }
        task.result().complete(result);
    }
}
