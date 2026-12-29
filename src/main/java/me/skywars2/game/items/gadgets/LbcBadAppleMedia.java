package me.skywars2.game.items.gadgets;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/** Immutable bit-packed frames. Playback and checkpoint cursors belong to the caller. */
public final class LbcBadAppleMedia {
    private static final String RESOURCE = "/skywars2/badapple.baf2";
    private static final int HEADER_BYTES = 16;
    private static final int SOURCE_BYTES = 10_678_950;
    private static final String SOURCE_SHA256 =
            "e53daa853cc81ae7356e09f9757401ecefe9c5efb2c39b86448ca01281de23cb";

    private final byte[] media;
    private final int width;
    private final int height;
    private final int frameCount;
    private final int pixelCount;
    private final int frameBytes;

    private LbcBadAppleMedia(byte[] ownedBytes) {
        if (ownedBytes.length < HEADER_BYTES) throw new IllegalArgumentException("Truncated BAF2 header");
        ByteBuffer header = ByteBuffer.wrap(ownedBytes, 0, HEADER_BYTES).order(ByteOrder.BIG_ENDIAN);
        if (header.getInt() != 0x42414632) throw new IllegalArgumentException("Invalid BAF2 magic");
        width = header.getInt();
        height = header.getInt();
        frameCount = header.getInt();
        long pixels = (long) width * height;
        long stride = (pixels + 7L) / 8L;
        if (width <= 0 || height <= 0 || frameCount <= 0 || pixels > Integer.MAX_VALUE
                || stride > Integer.MAX_VALUE
                || HEADER_BYTES + stride * frameCount != ownedBytes.length)
            throw new IllegalArgumentException("Invalid BAF2 dimensions or payload length");
        if (width != 228 || height != 171 || frameCount != 2191 || ownedBytes.length != SOURCE_BYTES)
            throw new IllegalArgumentException("Unexpected Bad Apple source media");
        pixelCount = (int) pixels;
        frameBytes = (int) stride;
        try {
            String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(ownedBytes));
            if (!SOURCE_SHA256.equals(sha)) throw new IllegalArgumentException("Bad Apple source SHA-256 mismatch");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
        // Resolve the XOR chain in place once, after validation. The same 10.7 MB now
        // gives constant-time random access without a decode queue or a second movie.
        for (int i = HEADER_BYTES + frameBytes; i < ownedBytes.length; i++)
            ownedBytes[i] ^= ownedBytes[i - frameBytes];
        media = ownedBytes;
    }

    private static final class Holder {
        private static final LbcBadAppleMedia INSTANCE = load();
    }

    /** Call during bootstrap to complete the sole resource read before any playback work. */
    public static LbcBadAppleMedia instance() { return Holder.INSTANCE; }

    private static LbcBadAppleMedia load() {
        try (InputStream input = LbcBadAppleMedia.class.getResourceAsStream(RESOURCE)) {
            if (input == null) throw new IllegalStateException("Missing Bad Apple media " + RESOURCE);
            // Bounded even for an accidentally replaced resource; reject trailing and missing bytes.
            return new LbcBadAppleMedia(input.readNBytes(SOURCE_BYTES + 1));
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot load Bad Apple media", failure);
        }
    }

    public int width() { return width; }
    public int height() { return height; }
    public int frameCount() { return frameCount; }
    public int pixelCount() { return pixelCount; }
    public int frameBytes() { return frameBytes; }

    /** One immutable packed row of the time index, even after a long server stall. */
    void decodeFrame(int targetFrame, byte[] destination) {
        checkFrame(targetFrame);
        checkBuffer(destination);
        System.arraycopy(media, HEADER_BYTES + targetFrame * frameBytes, destination, 0, frameBytes);
    }

    /** Caller-owned packed absolute frame, useful for activation or checkpoint reconstruction. */
    public byte[] newFrame(int targetFrame) {
        byte[] result = new byte[frameBytes];
        decodeFrame(targetFrame, result);
        return result;
    }

    /** A current index of -1 initializes the caller buffer. */
    public void moveFrame(int currentFrame, int targetFrame, byte[] destination) {
        if (currentFrame != -1) checkFrame(currentFrame);
        decodeFrame(targetFrame, destination);
    }

    /** Judge lateness against the next unpainted frame, not the last completed one. */
    public static int nextPaint(int applied, int due) {
        return due - applied >= 4 ? due : Math.min(applied + 1, due);
    }

    public int elapsedTicks(long activeNanos) {
        return (int)Math.min(frameCount * 2L, activeNanos / 50_000_000L);
    }

    /** Source order: z * width + x, least significant bit first; one means white concrete. */
    public boolean white(byte[] absoluteFrame, int pixel) {
        checkBuffer(absoluteFrame);
        Objects.checkIndex(pixel, pixelCount);
        return (absoluteFrame[pixel >>> 3] & (1 << (pixel & 7))) != 0;
    }

    private void checkFrame(int frame) { Objects.checkIndex(frame, frameCount); }

    private void checkBuffer(byte[] destination) {
        if (destination.length != frameBytes)
            throw new IllegalArgumentException("Bad Apple frame buffer must have " + frameBytes + " bytes");
    }
}
