package me.skywars2.game.shop;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.PlainMessage;

/** Renders a bank payload as opaque, integer-aligned pixels in a vanilla dialog. */
public final class PaymentQr {
    private static final FontDescription.Resource FONT =
            new FontDescription.Resource(Identifier.parse("skywars2:payment_qr"));
    private static final int MAX_SIDE = 73; // Version 12 plus four quiet modules on each side.
    private static final int SCALE = 2;
    private static final int BITS = 4;
    private static final int ROW_BASE = 0xe000;
    private static final char KERN = '\uf000';
    private static final char BLANK = '\uf001';
    private static final int REWIND = 0xf100;

    private PaymentQr() {}

    /** Includes the white quiet zone. Each true cell represents a dark module. */
    public static boolean[][] matrix(String payload) {
        if (payload == null || payload.isEmpty() || payload.length() > 280
                || !payload.chars().allMatch(c -> c >= 0x21 && c <= 0x7e)) {
            throw new IllegalArgumentException("Invalid QR payload");
        }
        try {
            var bits = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 0, 0,
                    Map.of(EncodeHintType.MARGIN, 4, EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M));
            int side = bits.getWidth();
            if (side > MAX_SIDE) throw new IllegalArgumentException("QR exceeds the dialog font");
            var result = new boolean[side][side];
            for (int y = 0; y < side; y++) {
                for (int x = 0; x < side; x++) result[y][x] = bits.get(x, y);
            }
            return result;
        } catch (WriterException error) {
            throw new IllegalArgumentException("Could not encode payment QR", error);
        }
    }

    public static List<DialogBody> render(String payload) {
        var bits = matrix(payload);
        int side = bits.length;
        int groups = Math.ceilDiv(side, BITS);
        int left = (groups * BITS - side) / 2;
        var text = new StringBuilder(side * groups * 2);
        // Each 8 x 2 glyph is one of 16 four-module strips. Negative advances
        // cancel the vanilla 1px gap and reset the pen for the next strip row.
        // The font's row-specific ascent controls Y independently of line spacing.
        for (int y = 0; y < side; y++) {
            if (y != 0) text.append((char) (REWIND + groups));
            for (int g = 0; g < groups; g++) {
                int mask = 0;
                for (int i = 0; i < BITS; i++) {
                    int x = g * BITS + i - left;
                    mask = (mask << 1) | (x >= 0 && x < side && bits[y][x] ? 1 : 0);
                }
                text.append((char) (ROW_BASE + y * 16 + mask)).append(KERN);
            }
        }
        // The top strip starts 5px below the line origin. Keep the dialog's
        // layout aware of the full height so buttons cannot obscure the code.
        int lines = Math.ceilDiv(5 + side * SCALE, 9);
        for (int i = 1; i < lines; i++) text.append('\n').append(BLANK);
        var image = Component.literal(text.toString()).withStyle(style -> style.withFont(FONT)
                .withColor(ChatFormatting.WHITE).withBold(false).withItalic(false).withoutShadow());
        return List.of(new PlainMessage(image, 160));
    }
}
