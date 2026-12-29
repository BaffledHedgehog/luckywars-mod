package me.skywars2.game.gui.hud;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/** Pass glyph coordinates through TAB's explicit shadow. The pack owns the artwork and clock. */
final class TabContrast {
    private TabContrast() {}

    // Vanilla formatting order. Leave custom colours exact rather than
    // quantising a gradient to one of the sixteen team colours.
    private static final int[] COLORS={0x000000,0x0000aa,0x00aa00,0x00aaaa,
            0xaa0000,0xaa00aa,0xffaa00,0xaaaaaa,0x555555,0x5555ff,0x55ff55,
            0x55ffff,0xff5555,0xff55ff,0xffff55,0xffffff};

    private static int palette(int rgb) {
        for(int i=0;i<COLORS.length;i++)if(COLORS[i]==rgb)return i;
        return -1;
    }

    static MutableComponent nickname(String name, Style inherited, int frame) {
        if(frame<17||frame>35||name.length()>16||!name.chars().allMatch(TabContrast::asciiGlyph))
            return Component.literal(name);
        boolean bold=inherited.isBold();
        int span=NameFrames.width(name,bold)+4;
        int team=inherited.getColor()==null?15:palette(inherited.getColor().getValue());
        if(team<0)return Component.literal(name);
        // ARGB: frame in alpha, then a six-bit signature, span and pen position
        // (7 bits each), and team. Neither the marker nor the split enters chat.
        int marker=((160+frame)<<24)|0xe80000|(span<<11)|team;
        // The pack paints ink in the explicit shadow pass and suppresses only
        // this reserved duplicate. Earlier packs still draw an almost identical
        // foreground (at most two RGB levels away), with the original advance.
        var fallback=Style.EMPTY.withColor(COLORS[team]^0x020102);
        var result=Component.empty();
        int x=0;
        for(int i=0;i<name.length();i++){
            String glyph=name.substring(i,i+1);
            result.append(Component.literal(glyph).setStyle(fallback.withShadowColor(marker|(x<<4))));
            x+=NameFrames.width(glyph,bold);
        }
        return result;
    }

    private static boolean asciiGlyph(int c) {
        return c>='a'&&c<='z'||c>='A'&&c<='Z'||c>='0'&&c<='9'||c=='_';
    }
}
