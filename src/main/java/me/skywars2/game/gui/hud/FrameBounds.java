package me.skywars2.game.gui.hud;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/** Vertical ink interval relative to the native nickname, bottom exclusive. */
public record FrameBounds(int top, int bottom) {
    static final FrameBounds PLAIN = new FrameBounds(0, 8);
    // The animated suffix uses an 11px glyph with ascent 9, including the ears and paws.
    private static final FrameBounds IGOR = new FrameBounds(-2, 9);
    private static final FontDescription FONT =
            new FontDescription.Resource(Identifier.parse("skywars2:name_frames"));
    private static final FrameBounds[] FRAMES = load();

    private static FrameBounds[] load() {
        try (var in = FrameBounds.class.getResourceAsStream("/skywars2/name_frame_bounds.json")) {
            var data = JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in),
                    StandardCharsets.UTF_8)).getAsJsonArray();
            var result = new FrameBounds[data.size()];
            for (int i = 0; i < result.length; i++) {
                var pair = data.get(i).getAsJsonArray();
                result[i] = new FrameBounds(pair.get(0).getAsInt(), pair.get(1).getAsInt());
            }
            return result;
        } catch (IOException error) {
            throw new IllegalStateException("Cannot read TAB frame metrics", error);
        }
    }

    public static FrameBounds of(ServerPlayer player) {
        return TabPresentation.bounds(player);
    }

    FrameBounds union(FrameBounds other) {
        if (other.top >= top && other.bottom <= bottom) return this;
        if (top >= other.top && bottom <= other.bottom) return other;
        return new FrameBounds(Math.min(top, other.top), Math.max(bottom, other.bottom));
    }

    // Measure rendered glyphs, not the profile: observers and legacy aliases
    // can suppress an equipped frame. Translations can contain several names.
    static FrameBounds measure(Component part) {
        if (part == null) return PLAIN;
        FrameBounds result = PLAIN;
        if (part.getContents() instanceof PlainTextContents literal && FONT.equals(part.getStyle().getFont())) {
            for (int i = 0; i < literal.text().length(); i++) {
                int id = literal.text().charAt(i) - 0xe100;
                if (id >= 0 && id < FRAMES.length) result = result.union(FRAMES[id]);
            }
        } else if (part.getContents() instanceof PlainTextContents suffix
                && me.skywars2.game.gui.LbcCosmetics.IGOR_FONT.equals(part.getStyle().getFont())
                && suffix.text().indexOf('\uE000') >= 0) {
            result = IGOR;
        } else if (part.getContents() instanceof TranslatableContents text) {
            for (var arg : text.getArgs()) if (arg instanceof Component child) result = result.union(measure(child));
        }
        for (var child : part.getSiblings()) result = result.union(measure(child));
        return result;
    }
}
