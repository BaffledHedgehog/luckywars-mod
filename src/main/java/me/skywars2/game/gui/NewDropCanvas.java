package me.skywars2.game.gui;

import java.util.List;
import java.util.Optional;
import me.skywars2.game.players.NewYearDrops;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

/** Fixed-width native text glyphs; colored crystals and selection borders are separate layers. */
public final class NewDropCanvas {
    public static final Identifier FONT=Identifier.parse("skywars2:new_drop_gui");
    public static final Identifier REWARD_FONT=Identifier.parse("skywars2:new_drop_reward");
    private static final int REWARD_FRAMES=24;
    private static final FontDescription.Resource LABELS=new FontDescription.Resource(Identifier.parse("skywars2:new_drop_labels"));
    public static final Identifier SEASONAL_FONT=Identifier.parse("skywars2:seasonal_catalog");
    public static final int COLUMNS=6, ROWS=4, PAGE_SIZE=COLUMNS*ROWS, WIDTH=404;
    public static final int OFFER_COLUMNS=3, OFFER_COUNT=OFFER_COLUMNS*(ROWS-1), OFFER_WIDTH=50;
    private static final List<String> FORMS=List.of("rhombus","cube","sphere","rod");
    // Padding comes from the pack, measured from each actual item texture.
    private static Component padding(int index) {
        return glyph(0xE200+index).withStyle(style->style.withFont(LABELS));
    }
    private NewDropCanvas() {}

    private static MutableComponent glyph(int code) {
        return Component.literal(String.valueOf((char)code)).withStyle(style->style
                .withFont(new FontDescription.Resource(FONT)).withColor(ChatFormatting.WHITE)
                .withItalic(false).withoutShadow());
    }
    public static MutableComponent gap(int pixels) {
        if(Math.abs(pixels)>512)throw new IllegalArgumentException("Canvas spacing");
        return glyph((pixels>=0?0xF000:0xF400)+Math.abs(pixels));
    }
    private static MutableComponent interactive(MutableComponent icon,Component hint,Identifier id) {
        return icon.withStyle(style->style.withHoverEvent(new HoverEvent.ShowText(hint))
                .withClickEvent(id==null?null:new ClickEvent.Custom(id,Optional.empty())));
    }
    private static MutableComponent slot(boolean selected,double quality) {
        if(selected)return glyph(0xE111);
        var base=glyph(0xE110);
        // A won item has its own gold overlay. Multipliers have no quality until a deposit is chosen.
        if(!Double.isFinite(quality))return base;
        return base.withStyle(s->s.withColor(0xffe6d8+NewYearRewardIcons.tier(quality)));
    }
    private static MutableComponent crystalLayer(int first,int form,int color) {
        // Keep random tints out of the nickname, glint and metal-cap control ranges.
        int tint=(color>=0xfe9600&&color<0xfeb900||color==LbcCosmetics.IGOR_MARKER||color>=0xffe6c0&&color<0xffe6dd
                ||color>=0xfffcc0&&color<0xfffce8)?color-0x10000:color;
        return glyph(first+form).withStyle(style->style.withColor(tint))
                .append(padding(form));
    }
    private static MutableComponent crystal(int form,int color,MutableComponent background) {
        return Component.empty().append(background).append(gap(-23)).append(gap(3))
                .append(crystalLayer(0xE100,form,color));
    }
    private static void digits(MutableComponent icon,String value,int base,int advance) {
        // Right align inside the border and return to the same 24px cell boundary.
        icon.append(gap(-3-value.length()*advance));
        for(int i=0;i<value.length();i++)icon.append(glyph(base+value.charAt(i)-'0')
                .withStyle(s->s.withFont(LABELS).withShadowColor(0xff171717)));
        icon.append(gap(3));
    }
    public static MutableComponent artifact(net.minecraft.server.level.ServerPlayer player,NewYearDrops.Drop drop,int copies,boolean selected,Identifier id,boolean highlight) {
        var stack=NewYearDrops.ARTIFACT.equals(drop.kind())?SantofactIcons.artifact(player,drop):
                NewYearRewardIcons.entry(drop.kind(),drop.quality(),copies);
        var title=stack.getHoverName();
        var hint=NewYearDrops.ARTIFACT.equals(drop.kind())?title.copy():
                NewYearRewardIcons.upgraderName(drop.kind()).withStyle(title.getStyle());
        hint.withStyle(style->style.withItalic(false));
        for(var line:stack.get(DataComponents.LORE).lines())hint.append("\n").append(line);
        // The transparent reward center leaves the ordinary green selection visible.
        // Draw the reward's outer gold edge last, over the complete existing cell.
        MutableComponent icon;
        if(NewYearDrops.ARTIFACT.equals(drop.kind())) {
            var artifact=drop.artifact();
            int form=FORMS.indexOf(artifact.form());
            if(form<0)throw new IllegalArgumentException("Unknown artifact form");
            icon=crystal(form,artifact.displayColor(),slot(selected,highlight?Double.NaN:artifact.quality()));
            if(artifact.bright())icon.append(gap(-21)).append(crystalLayer(0xE104,form,artifact.brightColor()));
        } else {
            icon=seasonalCell(NewYearRewardIcons.iconIndex(drop.kind()),slot(selected,highlight?Double.NaN:drop.quality()));
            if(copies>1) {
                String value=Integer.toString(copies);
                if(value.length()<=3)digits(icon,value,0xE300,6);
                else {
                    int split=Math.max(0,value.length()-5);
                    if(split>0)digits(icon,value.substring(0,split),0xE320,4);
                    digits(icon,value.substring(split),0xE310,4);
                }
            }
        }
        // A single dialog contains the entire cycle. The pack selects the visible
        // glyph using GameTime so vanilla keeps its scroll position and hover.
        if(highlight)for(int i=0;i<REWARD_FRAMES;i++){
            int marker=0xffe6c0+i;
            icon.append(gap(-24)).append(glyph(0xE000+i).withStyle(style->style
                    .withFont(new FontDescription.Resource(REWARD_FONT)).withColor(marker))).append(gap(1));
        }
        return interactive(icon,hint,id);
    }
    public static MutableComponent target(int mode,double quality,boolean selected,boolean enabled,Component hint,Identifier id) {
        var icon=Component.empty().append(crystal(0,enabled?0xc2a5ff:0x65727c,slot(selected,quality)))
                .append(glyph(0xE120+mode).withStyle(style->style.withFont(LABELS).withColor(enabled?0xffffff:0x65727c)));
        return interactive(icon,hint,enabled?id:null);
    }
    private static MutableComponent seasonalCell(int index,MutableComponent background) {
        int tint=NewYearDrops.IGOR.equals(NewYearDrops.fixedOutputs().get(index).kind())?LbcCosmetics.IGOR_MARKER:0xffffff;
        return Component.empty().append(background).append(gap(-23)).append(gap(3))
                .append(glyph(0xE000+index).withStyle(s->s.withFont(new FontDescription.Resource(SEASONAL_FONT)).withColor(tint)))
                .append(padding(FORMS.size()+index));
    }
    public static MutableComponent fixedTarget(int index,boolean selected,boolean enabled,Component hint,Identifier id) {
        double quality=NewYearDrops.fixedOutputs().get(index).quality();
        var icon=seasonalCell(index,slot(selected,quality)).append(glyph(0xE100+NewYearRewardIcons.tier(quality))
                .withStyle(s->s.withFont(LABELS)));
        return interactive(icon,hint,enabled?id:null);
    }
    public static MutableComponent navigation(boolean next,Identifier id,Component pageHint) {
        return interactive(Component.empty().append(glyph(next?0xE131:0xE130)).append(gap(1)),
                Component.translatable(next?"skywars2.santofact.next":"skywars2.santofact.previous")
                        .append("\n").append(pageHint),id);
    }
    public static MutableComponent anchor() {return glyph(0xE140);}
    public static MutableComponent wheel(NewDropRoulette.Frame frame) {
        // Every layer advances 81px. Return to the same origin before each overlay.
        var pointers=glyph(0xE700+frame.pointer());
        if(frame.pointers().size()>1) {
            // All pointer and backspace glyphs share the same font and style.
            // Encode one literal instead of two styled components per arrow.
            var layers=new StringBuilder(frame.pointers().size()*2);
            for(int angle:frame.pointers()) {
                if(!layers.isEmpty())layers.append((char)(0xF400+81));
                layers.append((char)(0xE700+angle));
            }
            pointers=Component.literal(layers.toString()).setStyle(pointers.getStyle());
        }
        return Component.empty().append(glyph(0xE400)).append(gap(-81))
                .append(glyph(0xE500+frame.sector())).append(gap(-81))
                .append(pointers);
    }
}
