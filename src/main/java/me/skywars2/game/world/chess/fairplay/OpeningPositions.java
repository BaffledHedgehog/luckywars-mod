package me.skywars2.game.world.chess.fairplay;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

final class OpeningPositions {
    private static final String BUNDLED_BOOK = "/skywars2/chess/opening-positions.epd";
    private static final int MAX_POSITIONS = 100_000;
    private static final int MAX_BYTES = 8 * 1024 * 1024;

    private final Set<String> positions;

    private OpeningPositions(Set<String> positions) {
        this.positions = Set.copyOf(positions);
    }

    static OpeningPositions load(String override) throws IOException {
        if (override.isEmpty()) {
            try (var stream = OpeningPositions.class.getResourceAsStream(BUNDLED_BOOK)) {
                if (stream == null) {
                    throw new IOException("Opening position resource is missing");
                }
                return read(new BufferedReader(new InputStreamReader(stream, StandardCharsets.US_ASCII)));
            }
        }
        Path path = Path.of(override);
        if (!Files.isRegularFile(path) || Files.size(path) > MAX_BYTES) {
            throw new IOException("Opening position file is invalid");
        }
        try (var reader = Files.newBufferedReader(path, StandardCharsets.US_ASCII)) {
            return read(reader);
        }
    }

    private static OpeningPositions read(BufferedReader reader) throws IOException {
        var positions = new HashSet<String>();
        int lines = 0;
        for (String line = reader.readLine(); line != null; line = reader.readLine()) {
            if (++lines > MAX_POSITIONS || line.length() > 100) {
                throw new IOException("Opening position file exceeds its limit");
            }
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] fields = line.strip().split(" ");
            if (fields.length != 4 || !(fields[1].equals("w") || fields[1].equals("b"))) {
                throw new IOException("Invalid four-field opening position");
            }
            positions.add(fields[0] + " " + fields[1] + " " + fields[2] + " -");
        }
        if (positions.isEmpty()) {
            throw new IOException("Opening position file is empty");
        }
        return new OpeningPositions(positions);
    }

    boolean contains(String key) {
        return positions.contains(key);
    }
}
