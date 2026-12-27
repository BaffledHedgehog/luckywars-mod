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
    public static final int REWARD_FRAMES=24;
    public static final Identifier SEASONAL_FONT=Identifier.parse("skywars2:seasonal_catalog");
    public static final int COLUMNS=6, ROWS=7, PAGE_SIZE=18, WIDTH=384;
    private static final List<String> FORMS=List.of("rhombus","cube","sphere","rod");
    private static final int[] ADVANCES={16,15,16,16};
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
    private static MutableComponent crystal(int form,int color,boolean selected) {
        return Component.empty().append(glyph(selected?0xE111:0xE110)).append(gap(-23)).append(gap(3))
                .append(glyph(0xE100+form).withStyle(style->style.withColor(color)))
                .append(gap(21-ADVANCES[form]));
    }
    public static MutableComponent artifact(net.minecraft.server.level.ServerPlayer player,NewYearDrops.Drop drop,boolean selected,Identifier id) {
        return artifact(player,drop,selected,id,-1);
    }
    public static MutableComponent artifact(net.minecraft.server.level.ServerPlayer player,NewYearDrops.Drop drop,boolean selected,Identifier id,int rewardFrame) {
        var stack=NewYearRewardIcons.drop(player,drop);
        var hint=stack.getHoverName().copy().withStyle(style->style.withItalic(false));
        for(var line:stack.get(DataComponents.LORE).lines())hint.append("\n").append(line);
        // The transparent reward center leaves the ordinary green selection visible.
        // Draw the reward's outer gold edge last, over the complete existing cell.
        MutableComponent icon;
        if(NewYearDrops.ARTIFACT.equals(drop.kind())) {
            int form=FORMS.indexOf(drop.artifact().form());
            if(form<0)throw new IllegalArgumentException("Unknown artifact form");
            icon=crystal(form,drop.artifact().color(),selected);
        } else icon=seasonalCell(NewYearRewardIcons.iconIndex(drop.kind()),selected);
        if(rewardFrame>=0)icon.append(gap(-24)).append(glyph(0xE000+Math.floorMod(rewardFrame,REWARD_FRAMES))
                .withStyle(style->style.withFont(new FontDescription.Resource(REWARD_FONT)))).append(gap(1));
        return interactive(icon,hint,id);
    }
    public static MutableComponent target(int mode,boolean selected,boolean enabled,Component hint,Identifier id) {
        var icon=Component.empty().append(crystal(0,enabled?0xc2a5ff:0x65727c,selected))
                .append(glyph(0xE120+mode).withStyle(style->style.withColor(enabled?0xffffff:0x65727c)))
                .append(gap(39));
        return interactive(icon,hint,enabled?id:null);
    }
    private static MutableComponent seasonalCell(int index,boolean selected) {
        return Component.empty().append(glyph(selected?0xE111:0xE110)).append(gap(-23)).append(gap(3))
                .append(glyph(0xE000+index).withStyle(s->s.withFont(new FontDescription.Resource(SEASONAL_FONT))))
                .append(gap(4));
    }
    public static MutableComponent fixedTarget(int index,boolean selected,boolean enabled,Component hint,Identifier id) {
        var icon=seasonalCell(index,selected).append(glyph(0xE100+(NewYearDrops.fixedOutputs().get(index).quality()>=10000?4:NewYearDrops.fixedOutputs().get(index).quality()>=500?3:NewYearDrops.fixedOutputs().get(index).quality()>=200?2:NewYearDrops.fixedOutputs().get(index).quality()>=100?1:0))
                .withStyle(s->s.withFont(new FontDescription.Resource(SEASONAL_FONT)))).append(gap(39));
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
        return Component.empty().append(glyph(0xE400)).append(gap(-81))
                .append(glyph(0xE500+frame.sector())).append(gap(-81))
                .append(glyph(0xE700+frame.pointer()));
    }
}
