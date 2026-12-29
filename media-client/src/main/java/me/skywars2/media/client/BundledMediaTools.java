package me.skywars2.media.client;

import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Extract only this JAR's native tools into a versioned local cache, without downloads or reflection. */
final class BundledMediaTools {
    private BundledMediaTools() {}

    private static Optional<Mp4Decoder.Tools> loaded;

    static synchronized Optional<Mp4Decoder.Tools> find() {
        if (loaded == null) loaded = load();
        return loaded;
    }

    private static Optional<Mp4Decoder.Tools> load() {
        String os=System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String platform=(os.startsWith("windows")?"windows":os.contains("mac")?"macosx":"linux")+"-"
                +(Set.of("aarch64","arm64").contains(System.getProperty("os.arch"))?"arm64":"x86_64");
        String root="/skywars2/media/native/"+platform+"/";
        try(var stream=BundledMediaTools.class.getResourceAsStream(root+"manifest.properties")) {
            if(stream==null)return Optional.empty();
            var manifest=new Properties();manifest.load(stream);
            String version=manifest.getProperty("version");
            if(version==null||!version.matches("[0-9.\\-]+"))throw new IOException("Invalid bundled tool version");
            Path cache=Path.of(System.getProperty("skywars2.media.toolCache","skywars2-media-tools"))
                    .toAbsolutePath().normalize().resolve(version).resolve(platform);
            Files.createDirectories(cache);
            var files = new ArrayList<Path>();
            for(String name:new TreeSet<>(manifest.stringPropertyNames())) {
                if(name.equals("version"))continue;
                if(!name.matches("[A-Za-z0-9_.+\\-]+") || !name.endsWith(".dll"))throw new IOException("Invalid bundled tool entry");
                String hash=manifest.getProperty(name);
                Path file=cache.resolve(name);
                if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||!hash.equals(digest(file))) {
                    Path temporary=Files.createTempFile(cache,"unpack-",".tmp");
                    try {
                        try(var binary=BundledMediaTools.class.getResourceAsStream(root+name)) {
                            if(binary==null)throw new IOException("Missing bundled tool entry");
                            Files.copy(binary,temporary,StandardCopyOption.REPLACE_EXISTING);
                        }
                        if(!hash.equals(digest(temporary)))throw new IOException("Bundled tool checksum mismatch");
                        Files.move(temporary,file,StandardCopyOption.REPLACE_EXISTING);
                    } finally { Files.deleteIfExists(temporary); }
                }
                files.add(file);
            }
            // Load verified dependencies by absolute path in dependency order. Do not rely on PATH.
            var order = List.of("dav1d", "avutil", "swresample", "swscale", "avcodec", "avformat", "skywars2_media");
            files.sort(Comparator.comparingInt(path -> priority(path, order)));
            if(files.isEmpty() || !files.getLast().endsWith("skywars2_media.dll"))
                throw new IOException("Missing media bridge");
            for (var file : files) System.load(file.toString());
            return Optional.of(Mp4Decoder.Tools.BUNDLED);
        } catch(IOException|RuntimeException|LinkageError error) {
            org.slf4j.LoggerFactory.getLogger("skywars2-media").warn("Bundled phone decoder unavailable ({})",error.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private static int priority(Path file, List<String> order) {
        String name = file.getFileName().toString();
        for (int i=0; i<order.size(); i++) if (name.contains(order.get(i))) return i;
        throw new IllegalArgumentException("Unrecognized decoder library");
    }

    private static String digest(Path path)throws IOException {
        try {
            var digest=MessageDigest.getInstance("SHA-256");
            try(var input=Files.newInputStream(path)){
                byte[] buffer=new byte[65536];int count;
                while((count=input.read(buffer))!=-1)digest.update(buffer,0,count);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch(NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
}
