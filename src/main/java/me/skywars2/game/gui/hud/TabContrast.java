package me.skywars2.game.gui.hud;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/** Pass glyph coordinates through TAB's explicit shadow. The pack owns the artwork and clock. */
final class TabContrast {
    private TabContrast() {}

    // Vanilla formatting order. For custom RGB only the contrast estimate is
    // quantised, the foreground still inherits the original unmodified style.
    private static final int[] COLORS={0x000000,0x0000aa,0x00aa00,0x00aaaa,
            0xaa0000,0xaa00aa,0xffaa00,0xaaaaaa,0x555555,0x5555ff,0x55ff55,
            0x55ffff,0xff5555,0xff55ff,0xffff55,0xffffff};

    private static int palette(int rgb) {
        int best=0, distance=Integer.MAX_VALUE;
        for(int i=0;i<COLORS.length;i++){
            int c=COLORS[i];
            int r=(rgb>>16&255)-(c>>16), g=(rgb>>8&255)-(c>>8&255), b=(rgb&255)-(c&255);
            int d=2*r*r+5*g*g+b*b;
            if(d==0)return i;
            if(d<distance){best=i;distance=d;}
        }
        return best;
    }

    static MutableComponent nickname(String name, Style inherited, int frame) {
        if(frame<1||frame>35||name.length()>16||!name.chars().allMatch(TabContrast::asciiGlyph))
            return Component.literal(name);
        boolean bold=inherited.isBold();
        int span=NameFrames.width(name,bold)+4;
        int team=inherited.getColor()==null?15:palette(inherited.getColor().getValue());
        // ARGB: frame in alpha, then a six-bit signature, span and pen position
        // (7 bits each), and team. Neither the marker nor the split enters chat.
        int marker=((160+frame)<<24)|0xe80000|(span<<11)|team;
        var result=Component.empty();
        int x=0;
        for(int i=0;i<name.length();i++){
            String glyph=name.substring(i,i+1);
            result.append(Component.literal(glyph).setStyle(Style.EMPTY.withShadowColor(marker|(x<<4))));
            x+=NameFrames.width(glyph,bold);
        }
        return result;
    }

    private static boolean asciiGlyph(int c) {
        return c>='a'&&c<='z'||c>='A'&&c<='Z'||c>='0'&&c<='9'||c=='_';
    }
}
