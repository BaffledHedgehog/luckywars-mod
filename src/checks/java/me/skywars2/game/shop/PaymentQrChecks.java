package me.skywars2.game.shop;

import com.google.zxing.qrcode.decoder.Decoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import net.minecraft.server.dialog.body.PlainMessage;

/** Reconstruct the client bitmap from the exact codepoints sent by the dialog. */
public final class PaymentQrChecks {
    private PaymentQrChecks() {}

    public static void run() throws Exception {
        for (String payload : new String[] {
                "A",
                "https://example.invalid/sbp/order?type=02&bank=100000000001&sum=12345&cur=RUB",
                "x".repeat(280)
        }) verify(payload);
        for (String malformed : new String[] {null, "", "a\nb", "a\u0000b", "x".repeat(281)}) {
            try {
                PaymentQr.render(malformed);
                throw new AssertionError("Invalid QR payload accepted");
            } catch (IllegalArgumentException expected) {
                // Invalid payloads cannot produce text controls or unbounded packets.
            }
        }
    }

    private static void verify(String payload) throws Exception {
        boolean[][] expected = PaymentQr.matrix(payload);
        int side = expected.length;
        int width = Math.ceilDiv(side, 4) * 4;
        int left = (width - side) / 2;
        var body = PaymentQr.render(payload);
        if (body.size() != 1 || !(body.getFirst() instanceof PlainMessage message))
            throw new AssertionError("Payment must use a single native message");
        String text = message.contents().getString();
        String[] lines = text.split("\\n", -1);
        if (lines.length * 9 < 5 + side * 2 || lines.length > 17
                || text.getBytes(StandardCharsets.UTF_8).length > 9000)
            throw new AssertionError("QR dialog size");
        boolean[][] actual = new boolean[side][side];
        int cursor = 0;
        int row = 0;
        for (char c : lines[0].toCharArray()) {
            if (c == 0xf000) {
                cursor--;
            } else if (c >= 0xf108 && c <= 0xf113) {
                if (cursor != width * 2) throw new AssertionError("Short row");
                cursor -= (c - 0xf100) * 8;
                if (cursor != 0) throw new AssertionError("Incorrect rewind");
                row++;
            } else {
                if ((c - 0xe000) / 16 != row || cursor % 2 != 0 || cursor >= width * 2)
                    throw new AssertionError("Misaligned QR glyph");
                for (int bit = 0; bit < 4; bit++) {
                    int x = cursor / 2 + bit - left;
                    boolean dark = (c & (8 >> bit)) != 0;
                    if (dark && (x < 4 || row < 4 || x >= side - 4 || row >= side - 4))
                        throw new AssertionError("Quiet zone obscured");
                    if (x >= 0 && x < side) actual[row][x] = dark;
                }
                cursor += 9;
            }
        }
        if (cursor != width * 2 || row != side - 1 || !Arrays.deepEquals(expected, actual))
            throw new AssertionError("QR dialog glyphs differ from matrix");
        boolean[][] symbol = new boolean[side - 8][side - 8];
        for (int y = 0; y < symbol.length; y++)
            System.arraycopy(actual[y + 4], 4, symbol[y], 0, symbol.length);
        if (!new Decoder().decode(symbol).getText().equals(payload))
            throw new AssertionError("QR dialog does not decode to its payload");
    }
}
