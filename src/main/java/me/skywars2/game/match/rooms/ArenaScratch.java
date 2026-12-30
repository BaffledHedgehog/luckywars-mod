package me.skywars2.game.match.rooms;

import me.skywars2.SkyWars2;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Never import the previous transient world, even after an unclean shutdown.
 * Only our marked scratch directories may be collected. The normal region
 * folders (including the original overworld and Imprinted) are never deleted.
 */
public final class ArenaScratch {
    private static final String OWNER = ".luckywars-disposable-v1";
    private final Map<Path,Path> directories = new HashMap<>();

    public static boolean temporary(ResourceKey<Level> key) {
        var id = key.identifier();
        return id.getNamespace().equals("skywars2") && switch (id.getPath()) {
            case "arena_2", "arena_3", "imprinted_2", "imprinted_3" -> true;
            default -> false;
        };
    }

    public synchronized Path path(Path vanilla) {
        return directories.computeIfAbsent(vanilla, ArenaScratch::create);
    }

    private static Path create(Path vanilla) {
        try {
            var scratch = vanilla.resolve("luckywars-sessions");
            Files.createDirectories(scratch);
            if (Files.isSymbolicLink(scratch) || !scratch.toRealPath().getParent().equals(vanilla.toRealPath()))
                throw new IOException("Refusing redirected arena scratch storage");
            var directory = Files.createDirectory(scratch.resolve(UUID.randomUUID().toString()));
            Files.createFile(directory.resolve(OWNER));
            // Snapshot candidates under the world lock. A later boot cannot be included.
            try (var old = Files.list(scratch)) {
                var candidates = old.filter(p -> !p.equals(directory)).filter(ArenaScratch::marked).toList();
                if (!candidates.isEmpty()) Util.ioPool().execute(() -> candidates.forEach(ArenaScratch::retire));
            }
            return directory;
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException("Cannot open disposable LuckyWars arena", failure);
        }
    }

    private static boolean marked(Path path) {
        return path.getFileName().toString().matches("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")
                && Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)
                && Files.isRegularFile(path.resolve(OWNER), LinkOption.NOFOLLOW_LINKS);
    }

    private static void retire(Path path) {
        if (!marked(path)) return;
        try {
            Path root = path.toRealPath();
            Files.walkFileTree(path, new SimpleFileVisitor<>() {
                @Override public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) throws IOException {
                    if (!directory.toRealPath().startsWith(root)) throw new IOException("Redirected directory");
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                    if (!file.equals(path.resolve(OWNER))) Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult postVisitDirectory(Path directory, IOException error) throws IOException {
                    if (error != null) throw error;
                    if (directory.equals(path)) Files.delete(path.resolve(OWNER));
                    Files.delete(directory);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException error) {
            SkyWars2.LOGGER.warn("Could not clear previous disposable arena session {}", path, error);
        }
    }
}
