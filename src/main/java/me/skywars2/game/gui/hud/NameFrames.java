package me.skywars2.game.gui.hud;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.HashMap;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.players.PlayerStore;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.resources.Identifier;

/** Pixel-width frame layers consume only padding; the native nickname remains the actual text. */
public final class NameFrames {
    private static final String[] KEYS={"skywars2.name_frame.01.name",
            "skywars2.name_frame.02.name",
            "skywars2.name_frame.03.name",
            "skywars2.name_frame.04.name",
            "skywars2.name_frame.05.name",
            "skywars2.name_frame.06.name",
            "skywars2.name_frame.07.name",
            "skywars2.name_frame.08.name",
            "skywars2.name_frame.09.name",
            "skywars2.name_frame.10.name",
            "skywars2.name_frame.11.name",
            "skywars2.name_frame.12.name",
            "skywars2.name_frame.13.name",
            "skywars2.name_frame.14.name",
            "skywars2.name_frame.15.name",
            "skywars2.name_frame.16.name",
            "skywars2.name_frame.17.name",
            "skywars2.name_frame.18.name",
            "skywars2.name_frame.19.name",
            "skywars2.name_frame.20.name",
            "skywars2.name_frame.21.name",
            "skywars2.name_frame.22.name",
            "skywars2.name_frame.23.name",
            "skywars2.name_frame.24.name",
            "skywars2.name_frame.25.name",
            "skywars2.name_frame.26.name",
            "skywars2.name_frame.27.name",
            "skywars2.name_frame.28.name",
            "skywars2.name_frame.29.name",
            "skywars2.name_frame.30.name",
            "skywars2.name_frame.31.name",
            "skywars2.name_frame.32.name",
            "skywars2.name_frame.33.name",
            "skywars2.name_frame.34.name",
            "skywars2.name_frame.35.name"};
    private static final Style FONT=Style.EMPTY.withFont(new FontDescription.Resource(Identifier.parse("skywars2:name_frames")))
            .withBold(false).withItalic(false).withColor(0xffffff).withoutShadow();
    private static final Style EPIC_SPACING=FONT.withFont(new FontDescription.Resource(Identifier.parse("skywars2:epic_spacing")));
    private static final Map<Integer,Integer> WIDTHS=widths();
    private NameFrames(){}
    private static Map<Integer,Integer> widths(){
        try(var in=NameFrames.class.getResourceAsStream("/skywars2/name_frame_metrics.json")){
            var data=com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(java.util.Objects.requireNonNull(in),StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("widths");
            var values=new HashMap<Integer,Integer>();data.entrySet().forEach(e->values.put(e.getKey().codePointAt(0),e.getValue().getAsInt()));return Map.copyOf(values);
        }catch(java.io.IOException error){throw new IllegalStateException("Missing nickname glyph metrics",error);}
    }
    public static Component title(int id){
        if(id<1||id>KEYS.length)throw new IllegalArgumentException("Unknown frame");
        // The menu applies rarity color to the parent. Keep every letter on its own child.
        if(id==33)return Component.empty()
                .append(Component.translatableWithFallback("skywars2.name_frame.33.letter.1","L").withColor(0xff5555))
                .append(Component.translatableWithFallback("skywars2.name_frame.33.letter.2","G").withColor(0xffff55))
                .append(Component.translatableWithFallback("skywars2.name_frame.33.letter.3","B").withColor(0x55ff55))
                .append(Component.translatableWithFallback("skywars2.name_frame.33.letter.4","T").withColor(0xff69b4));
        return Component.translatable(KEYS[id-1]);
    }
    public static int selected(PlayerStore.Profile p){return NewYearDrops.ownsFrame(p,p.nameFrame)?p.nameFrame:0;}
    public static int width(String name,boolean bold){return name.codePoints().map(c->WIDTHS.getOrDefault(c,6)+(bold?1:0)).sum();}
    private static MutableComponent glyph(int code){return Component.literal(String.valueOf((char)code)).setStyle(FONT);}
    private static MutableComponent cap(int variant,boolean right){
        var glyph=glyph((right?0xe200:0xe000)+variant);
        // The pack can opt out independently for each hand-edited sprite.
        if(variant>=31)return glyph.withColor(0xfffce0+2*(variant-31)+(right?1:0));
        return variant<16?glyph.withColor(0xfffcc0+(right?16:0)+variant):glyph;
    }
    public static MutableComponent gap(int pixels){
        var result=Component.empty();while(pixels!=0){int part=Math.max(-512,Math.min(512,pixels));result.append(glyph((part>=0?0xf000:0xf400)+Math.abs(part)));pixels-=part;}return result;
    }
    // The local pack knows the actual tile widths. Three advances per width move
    // the tail, centre the nickname and restore the outer edge before the postfix.
    private static MutableComponent epicSpace(int id,int span,int phase){
        int code=0xe800+((id-27)*3+phase)*256+span;
        return Component.literal(String.valueOf((char)code)).setStyle(EPIC_SPACING);
    }
    public static Component prefix(int id,String name,boolean bold){
        if(id<1||id>KEYS.length)return Component.empty();int width=width(name,bold),variant=id-1;
        int span=Math.min(255,width+4);
        int marker=0xfe9600+(variant<<8)+span;
        boolean epic=id>=27&&id<=31;
        var result=Component.empty()
                .append(gap(7)).append(glyph(0xe600+variant))
                .append(glyph(0xe100+variant).withColor(marker)).append(glyph(0xe400+variant))
                .append(glyph(0xec00+variant)).append(gap(-6))
                .append(glyph(0xe800+variant)).append(cap(variant,false))
                .append(glyph(0xe300+variant)).append(glyph(0xea00+variant))
                .append(glyph(0xe600+variant)).append(gap(width+1));
        if(epic)result.append(epicSpace(id,span,0));
        result.append(glyph(0xeb00+variant)).append(cap(variant,true))
                .append(glyph(0xe500+variant)).append(glyph(0xe900+variant)).append(gap(7-width));
        if(epic)result.append(epicSpace(id,span,1));
        return result;
    }
    public static MutableComponent suffix(int id,String name,boolean bold){
        var result=gap(9).append(glyph(0xe700+id-1));
        if(id>=27&&id<=31)result.append(epicSpace(id,Math.min(255,width(name,bold)+4),2));
        return result;
    }
    public static Component decorate(Component original,String nickname,int id){
        if(id<1||id>KEYS.length)return original;
        return decorate(original,nickname,id,Style.EMPTY,new boolean[1]);
    }
    private static MutableComponent decorate(Component c,String nickname,int id,Style inherited,boolean[] done){
        var effective=c.getStyle().applyTo(inherited);MutableComponent copy;
        if(c.getContents() instanceof TranslatableContents translated){
            var args=translated.getArgs().clone();
            for(int i=0;i<args.length;i++)if(args[i] instanceof Component child)args[i]=decorate(child,nickname,id,effective,done);
            copy=Component.translatableWithFallback(translated.getKey(),translated.getFallback(),args).setStyle(c.getStyle());
        }else if(!done[0]&&c.getContents() instanceof PlainTextContents literal&&literal.text().equals(nickname)){
            done[0]=true;copy=Component.empty().setStyle(c.getStyle()).append(prefix(id,nickname,effective.isBold())).append(c.plainCopy().setStyle(c.getStyle())).append(suffix(id,nickname,effective.isBold()));
        }else copy=c.plainCopy().setStyle(c.getStyle());
        for(var child:c.getSiblings())copy.append(decorate(child,nickname,id,effective,done));return copy;
    }
}
