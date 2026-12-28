package me.skywars2.game.gui.hud;

import net.minecraft.network.chat.Style;

/** Project the native TAB shadow quad as a contrast outline only where needed. */
final class TabContrast {
    private TabContrast() {}

    // Sixteen equal-area luminance quantiles under letter strokes, sampled
    // across nickname lengths and animation phases. Keep the decision stable
    // for the whole cycle to avoid flashing when a highlight passes a glyph.
    private static final double[] L25={0.496,0.496,0.496,0.496,0.496,0.496,0.496,0.496,0.496,0.496,0.496,0.496,0.496,0.496,0.496,0.496};
    private static final double[] L29={0.141,0.141,0.141,0.141,0.959,0.959,0.959,0.959,0.959,0.959,0.959,0.959,0.959,0.959,0.959,0.959};
    private static final double[] L30={0.006,0.006,0.006,0.006,0.006,0.016,0.016,0.016,0.043,0.043,0.049,0.049,0.049,0.049,0.115,0.331};
    private static final double[] L31={0.119,0.432,0.432,0.432,0.432,0.86,0.86,0.86,1.0,1.0,1.0,1.0,1.0,1.0,1.0,1.0};
    private static final double[] L33={0.104,0.107,0.113,0.118,0.123,0.134,0.146,0.156,0.16,0.165,0.174,0.185,0.192,0.196,0.203,0.211};
    private static final double[] L34={0.032,0.032,0.032,0.032,0.032,0.032,0.032,0.032,0.032,0.032,0.032,0.064,0.197,0.344,0.409,0.409};
    private static final double[] L35={0.006,0.008,0.008,0.008,0.008,0.008,0.008,0.009,0.012,0.016,0.021,0.027,0.045,0.064,0.093,0.255};

    private static double linear(int channel) {
        double c=(channel&255)/255.0;
        return c<=.04045?c/12.92:Math.pow((c+.055)/1.055,2.4);
    }

    static Style nickname(Style style, Style inherited, int frame) {
        double[] background=switch(frame){
            case 25 -> L25;
            case 29 -> L29;
            case 30 -> L30;
            case 31 -> L31;
            case 33 -> L33;
            case 34 -> L34;
            case 35 -> L35;
            default -> null;
        };
        if(background==null)return style;
        var color=inherited.getColor();
        int rgb=color==null?0xffffff:color.getValue();
        double ink=.2126*linear(rgb>>16)+.7152*linear(rgb>>8)+.0722*linear(rgb);
        int low=0;
        for(double sample:background) {
            double ratio=(Math.max(ink,sample)+.05)/(Math.min(ink,sample)+.05);
            if(ratio<3)low++;
        }
        // At least a quarter of the sample must fall below 3:1. Select the
        // higher contrast of black and white without altering the team colour.
        if(low*4<background.length)return style;
        return style.withShadowColor(ink+.05<Math.sqrt(.05*1.05)?0xfffeba02:0xfffeba03);
    }
}
