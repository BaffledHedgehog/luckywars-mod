package me.skywars2.media.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import me.skywars2.media.MediaPackets;

/** One worker owns the decoder and releases it after the last read. Cancellation never waits for a frame. */
final class Mp4Decoder implements AutoCloseable {
    private static final long MAX_FILE_BYTES = 64L * 1024 * 1024;
    private static final int MAX_SECONDS = 300;

    enum Tools { BUNDLED }
    record Frame(long serial, NativeImage image, byte[] pcm) implements AutoCloseable {
        @Override public void close() { image.close(); }
    }

    private static native long openNative(byte[] file, int[] rate) throws IOException;
    private static native boolean nextNative(long handle, ByteBuffer rgba, byte[] pcm) throws IOException;
    private static native void cancelNative(long handle);
    private static native void closeNative(long handle);

    static Optional<Tools> findTools() { return BundledMediaTools.find(); }

    private final Path source;
    private volatile boolean cancelled;
    private long handle;
    private int serial;
    private boolean exhausted;
    private MediaRate frameRate = MediaRate.DEFAULT;

    Mp4Decoder(Path file, Tools tools) {
        Objects.requireNonNull(tools);
        source = file.toAbsolutePath().normalize();
    }

    MediaRate frameRate() { return frameRate; }

    private void start() throws IOException {
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) throw new IOException("media_mp4_source");
        long size = Files.size(source);
        if (size < 12 || size > MAX_FILE_BYTES) throw new IOException("media_mp4_size");
        int[] rate = new int[2];
        long opened = openNative(source.toString().getBytes(StandardCharsets.UTF_8), rate);
        if (opened == 0) throw new IOException("media_mp4_unsupported");
        synchronized (this) { handle = opened; }
        checkCancelled();
        if (rate[0] < rate[1]) throw new IOException("media_mp4_frame_rate");
        try { frameRate = new MediaRate(rate[0], rate[1]); }
        catch (IllegalArgumentException ex) { throw new IOException("media_mp4_frame_rate", ex); }
    }

    Frame next() throws IOException {
        checkCancelled();
        if (exhausted) return null;
        if (handle == 0) start();
        if (serial >= frameRate.framesFor(MAX_SECONDS)) {
            exhausted = true;
            return null;
        }
        byte[] pcm = new byte[frameRate.pcmBytes(serial)];
        var image = new NativeImage(MediaPackets.MAX_WIDTH, MediaPackets.MAX_HEIGHT, false);
        boolean transferred = false;
        try {
            // Write directly to the image owned by this frame. No loopback socket or RGBA heap copy.
            boolean decoded = nextNative(handle, image.getPixelBytes(), pcm);
            checkCancelled();
            if (!decoded) {
                if (serial == 0) throw new IOException("media_mp4_video_empty");
                exhausted = true;
                return null;
            }
            Frame result = new Frame(serial++, image, pcm);
            transferred = true;
            return result;
        } finally {
            if (!transferred) image.close();
        }
    }

    private void checkCancelled() throws InterruptedIOException {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new InterruptedIOException("media_mp4_cancelled");
    }

    synchronized void cancel() {
        cancelled = true;
        if (handle != 0) cancelNative(handle);
    }

    /** Only the decoding worker closes. Unpublish before freeing to exclude a concurrent cancel. */
    @Override public void close() {
        long opened;
        synchronized (this) {
            cancelled = true;
            opened = handle;
            handle = 0;
        }
        if (opened != 0) closeNative(opened);
    }
}
