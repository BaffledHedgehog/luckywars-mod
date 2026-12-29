package me.skywars2.game.gui.hud;

import java.math.BigDecimal;
import java.math.RoundingMode;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.util.StringDecomposer;

/** Assign the resource pack's no-shadow marker to custom actionbar glyphs only. */
public final class LbcHudIcons {
    public static final int COLOR = 0x4E5C24;

    private LbcHudIcons() { }

    public static MutableComponent cunnyDamageBuffer(double pending) {
        String number = BigDecimal.valueOf(pending).setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString();
        return Component.literal("  \uE177 ").append(Component.literal(number).withStyle(ChatFormatting.RED));
    }

    public static MutableComponent mark(Component component) {
        MutableComponent result;
        if (component.getContents() instanceof PlainTextContents literal && hasIcon(literal.text())) {
            var runs = new IconRuns(component.getStyle());
            // Read inline section-sign formatting so text following an icon
            // keeps its original color, even when the icon overrides that color.
            StringDecomposer.iterateFormatted(literal.text(), Style.EMPTY, runs::accept);
            runs.flush();
            result = runs.result;
        } else {
            // Keep translation keys and other component contents client-resolved.
            result = component.plainCopy().setStyle(component.getStyle());
        }
        // Keep the original tree on the wire. Pruning empty leaves drops a typical
        // mana row below the 256-byte compression threshold and doubles its size.
        for (var child : component.getSiblings()) result.append(mark(child));
        return result;
    }

    private static boolean hasIcon(String text) {
        // HUD glyphs all fit in a single UTF-16 code unit.
        for (int i = 0; i < text.length(); i++) if (isIcon(text.charAt(i))) return true;
        return false;
    }

    private static boolean isIcon(int codePoint) {
        // The pack's HUD/attribute glyph range; negative-space glyphs use F800+.
        return codePoint >= 0xE100 && codePoint <= 0xE2FF;
    }

    private static final class IconRuns {
        final MutableComponent result;
        final StringBuilder text = new StringBuilder();
        Style runStyle;

        IconRuns(Style style) {
            result = Component.empty().setStyle(style);
        }

        boolean accept(int index, Style style, int codePoint) {
            Style desired = isIcon(codePoint) ? style.withColor(COLOR) : style;
            if (!desired.equals(runStyle)) {
                flush();
                runStyle = desired;
            }
            text.appendCodePoint(codePoint);
            return true;
        }

        void flush() {
            if (!text.isEmpty()) {
                result.append(Component.literal(text.toString()).setStyle(runStyle));
                text.setLength(0);
            }
        }
    }
}
