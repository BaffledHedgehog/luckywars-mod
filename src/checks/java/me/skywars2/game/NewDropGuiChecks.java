package me.skywars2.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.stream.Stream;
import me.skywars2.game.gui.NewDropCanvas;
import me.skywars2.game.gui.NewDropRoulette;
import me.skywars2.game.gui.SantofactIcons;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.skills.levelups.Santofact;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.SimpleDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.PlainMessage;

/** Native component hit targets, tooltips, stable selection and bounded inventory windows. */
final class NewDropGuiChecks {
    private NewDropGuiChecks() {}
    private static void require(boolean value,String reason) {
        if(!value)throw new IllegalStateException("New Drop GUI: "+reason);
    }
    static Stream<Component> components(Component component) {
        return Stream.concat(Stream.of(component),component.getSiblings().stream().flatMap(NewDropGuiChecks::components));
    }
    static Stream<Component> contents(Dialog dialog) {
        return dialog.common().body().stream().filter(PlainMessage.class::isInstance)
                .map(PlainMessage.class::cast).map(PlainMessage::contents).flatMap(NewDropGuiChecks::components);
    }
    static Stream<Identifier> actions(Dialog dialog) {
        var text=contents(dialog).map(c->c.getStyle().getClickEvent()).filter(ClickEvent.Custom.class::isInstance)
                .map(ClickEvent.Custom.class::cast).map(ClickEvent.Custom::id);
        var buttons=dialog instanceof SimpleDialog simple?simple.mainActions().stream()
                .flatMap(b->b.action().stream()).filter(StaticAction.class::isInstance).map(StaticAction.class::cast)
                .map(a->((ClickEvent.Custom)a.value()).id()):Stream.<Identifier>empty();
        return Stream.concat(text,buttons).distinct();
    }
    static NewDropRoulette.Frame wheel(Dialog dialog) {
        String text=dialog.common().body().stream().filter(PlainMessage.class::isInstance)
                .map(PlainMessage.class::cast).map(b->b.contents().getString()).reduce("",String::concat);
        require(text.chars().filter(c->c==0xE400).count()==1,"exactly one center wheel");
        int sector=text.chars().filter(c->c>=0xE500&&c<=0xE668).findFirst().orElseThrow()-0xE500;
        int pointer=text.chars().filter(c->c>=0xE700&&c<0xE868).findFirst().orElseThrow()-0xE700;
        return new NewDropRoulette.Frame(sector,pointer);
    }
    private static Dialog dialog(WoolBucketChecks.Fixture f) {
        var packet=f.client.packets().stream().filter(ClientboundShowDialogPacket.class::isInstance)
                .map(ClientboundShowDialogPacket.class::cast).toList().getLast();
        var buffer=io.netty.buffer.Unpooled.buffer();
        try {
            ClientboundShowDialogPacket.CONTEXT_FREE_STREAM_CODEC.encode(buffer,packet);
            return ClientboundShowDialogPacket.CONTEXT_FREE_STREAM_CODEC.decode(buffer).dialog().value();
        } finally {buffer.release();}
    }
    private static void click(WoolBucketChecks.Fixture f,String verb,int index) {
        var id=actions(dialog(f)).filter(a->a.getPath().endsWith("/"+verb+"/"+index)).findFirst()
                .orElseThrow(()->new IllegalStateException("Missing action "+verb+"/"+index+": "+actions(dialog(f)).toList()));
        f.client.listener.handleCustomClickAction(new ServerboundCustomClickActionPacket(id,Optional.empty()));
    }
    private static long count(Dialog dialog,String verb) {
        return actions(dialog).filter(a->a.getPath().contains("/"+verb+"/")).count();
    }
    private static List<Integer> targets(Dialog dialog) {
        return actions(dialog).map(Identifier::getPath).filter(path->path.contains("/target/"))
                .map(path->Integer.parseInt(path.substring(path.lastIndexOf('/')+1))).toList();
    }
    private static void bonusHints(Dialog dialog) {
        require(contents(dialog).filter(c->c.getStyle().getClickEvent() instanceof ClickEvent.Custom click
                &&click.id().getPath().contains("/target/")&&c.getStyle().getHoverEvent() instanceof HoverEvent.ShowText hover
                &&components(hover.value()).anyMatch(line->line.getContents() instanceof
                net.minecraft.network.chat.contents.TranslatableContents tr&&tr.getKey().equals("skywars2.upgrader.random_bonuses")))
                .count()==4,"four artifact targets explain the random bonuses");
    }
    private static long borders(Dialog dialog) {
        return dialog.common().body().stream().filter(PlainMessage.class::isInstance).map(PlainMessage.class::cast)
                .mapToLong(b->b.contents().getString().chars().filter(c->c==0xE111).count()).sum();
    }
    private static void slotColor(Dialog dialog,String action,int marker) {
        var cell=contents(dialog).filter(c->c.getStyle().getClickEvent() instanceof ClickEvent.Custom click
                &&click.id().getPath().endsWith("/"+action)).findFirst().orElseThrow();
        var background=components(cell).filter(c->c.getSiblings().isEmpty()&&c.getString().equals("\uE110")).findFirst().orElseThrow();
        require(background.getStyle().getColor().getValue()==marker,"rarity for "+action);
    }
    static void export(WoolBucketChecks.Fixture f,String name) {
        try {
            var json=Dialog.DIRECT_CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE,dialog(f)).getOrThrow();
            java.nio.file.Files.writeString(java.nio.file.Path.of("../gui-"+name+".json"),json.toString());
        } catch(java.io.IOException error) {throw new IllegalStateException("GUI evidence export",error);}
    }
    static void run(WoolBucketChecks.Fixture f) {
        var p=f.game.players().get(f.owner.getUUID());var service=f.game.menus().newDrop();
        p.newYearDrops="[]";p.newYearUpgradePending="";
        var owned=new ArrayList<NewYearDrops.Drop>();
        for(int i=0;i<4*NewDropCanvas.PAGE_SIZE+1;i++) {
            var drop=NewYearDrops.Drop.artifact(Santofact.generate(new Random(900+i),i==0?1000:1,
                    t->SantofactIcons.supported(f.owner,t)));
            owned.add(drop);NewYearDrops.grant(p,drop);
        }
        String before=p.newYearDrops;service.open(f.owner);var first=dialog(f);
        export(f,"idle");
        require(count(first,"pick")==24&&count(first,"target")==9&&count(first,"roll")==0,
                "four rows of six inputs and three rows of selectable results before selection");
        require(wheel(first).sector()==0&&borders(first)==0,"neutral center wheel and no selected item initially");
        var firstPage=List.of(0,1,2,3,7,8,9,10,11);
        var legendaryPage=List.of(42,4,6,38,39,40,41,43,45);
        require(targets(first).equals(firstPage),"artifact choices precede common frames");
        bonusHints(first);
        slotColor(first,"pick/0",0xffe6d8);
        slotColor(first,"pick/1",0xffe6d8);
        slotColor(first,"target/0",0xffffff);
        slotColor(first,"target/3",0xffe6db);
        slotColor(first,"target/7",0xffe6d8);
        require(count(first,"inputs")==0&&count(first,"targets")==0,"no separate selection pages");
        var firstIcon=contents(first).filter(c->c.getStyle().getClickEvent() instanceof ClickEvent.Custom click
                &&click.id().getPath().endsWith("/pick/0")).findFirst().orElseThrow();
        require(firstIcon.getStyle().getHoverEvent() instanceof HoverEvent.ShowText hover
                &&hover.value().getString().lines().count()==7,"owned artifact hover contains name, quality, all three bonuses and both real statistic rows");
        var hover=((HoverEvent.ShowText)firstIcon.getStyle().getHoverEvent()).value();
        var effects=components(hover).filter(c->c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                &&text.getKey().equals("skywars2.santofact.perk_effect")).toList();
        require(effects.size()==3,"native hover retains three independently translatable effect lines");
        for(var effect:effects) {
            var text=(net.minecraft.network.chat.contents.TranslatableContents)effect.getContents();
            require("> %s: %s".equals(text.getFallback())&&text.getArgs().length==2,
                    "native dialog codec preserves fallback, attribute label and signed amount");
            var missing=Component.translatableWithFallback("skywars2.fixture.missing_effect_translation",text.getFallback(),text.getArgs());
            require(missing.getString().startsWith("> ")&&missing.getString().contains(": ")
                    &&missing.getString().contains(text.getArgs()[1].toString()),
                    "a client without the new pack translation still sees its effect value");
        }
        click(f,"offers",1);click(f,"offers",2);
        slotColor(dialog(f),"target/23",0xffe6d9);
        click(f,"offers",3);
        require(targets(dialog(f)).equals(List.of(30,31,32,44,33,34,35,36,37)),"rare sound before epic frames");
        slotColor(dialog(f),"target/33",0xffe6da);
        click(f,"offers",4);
        require(targets(dialog(f)).equals(legendaryPage),"new postfix follows previous legendary items");
        slotColor(dialog(f),"target/45",0xffe6db);
        click(f,"offers",5);
        require(targets(dialog(f)).equals(List.of(46,5)),"last legendary followed by the Q10000 request");
        slotColor(dialog(f),"target/46",0xffe6db);
        slotColor(dialog(f),"target/5",0xffe6dc);
        click(f,"offers",4);
        click(f,"target",42);
        require(borders(dialog(f))==1&&count(dialog(f),"roll")==0,"sound target selectable first without committing");
        click(f,"pick",23);
        require(borders(dialog(f))==2&&count(dialog(f),"roll")==1,"last fourth-row input matches sound chosen first");
        require(dialog(f).common().body().size()==2&&contents(dialog(f)).anyMatch(c->c.getContents() instanceof
                net.minecraft.network.chat.contents.TranslatableContents tr&&tr.getKey().equals("skywars2.upgrader.roulette_chance")),
                "ready pair replaces instructions with chance");
        export(f,"sound-ready");
        for(int page=1;page<=4;page++){
            click(f,"page",page);
            require(targets(dialog(f)).equals(legendaryPage),"left paging leaves offers unchanged");
        }
        require(count(dialog(f),"pick")==1,"last inventory window draws no empty item buttons");
        slotColor(dialog(f),"pick/0",0xffe6db);
        click(f,"pick",0);
        require(borders(dialog(f))==2&&targets(dialog(f)).equals(legendaryPage)&&wheel(dialog(f)).sector()==324,
                "Q1000 retains Q200 target at 90 percent without rearranging results");
        for(int page=3;page>=0;page--)click(f,"offers",page);
        require(targets(dialog(f)).equals(firstPage),"all cheaper rewards remain available");
        bonusHints(dialog(f));
        export(f,"selected");
        for(int mode=0;mode<4;mode++)slotColor(dialog(f),"target/"+mode,0xffe6db);
        click(f,"target",3);require(borders(dialog(f))==2&&count(dialog(f),"roll")==1,
                "one selected target at quality cap even when all modes produce1000");
        require(wheel(dialog(f)).sector()==288,"same quality80percent preview remains exact");
        export(f,"ready");
        click(f,"page",3);require(count(dialog(f),"pick")==NewDropCanvas.PAGE_SIZE&&borders(dialog(f))==1&&count(dialog(f),"roll")==1,
                "inventory window scroll keeps source and selected upgrade on same canvas");
        click(f,"page",2);click(f,"page",1);click(f,"page",0);
        export(f,"last");
        click(f,"pick",0);require(borders(dialog(f))==2&&count(dialog(f),"roll")==1,"new input retains compatible target");
        click(f,"pick",0);click(f,"target",0);
        require(borders(dialog(f))==1&&count(dialog(f),"roll")==0,"multiplier selectable before input");
        click(f,"pick",0);
        require(borders(dialog(f))==2&&count(dialog(f),"roll")==1&&wheel(dialog(f)).sector()>0,
                "multiplier selected first resolves after input selection");
        require(p.newYearDrops.equals(before)&&p.newYearUpgradePending.isEmpty(),"selection and navigation never consume or roll inventory");
        service.left(f.owner);p.newYearDrops="[]";
        String common=NewYearDrops.frameKind(1);
        for(var item:List.of(owned.getFirst(),NewYearDrops.Drop.fixed(NewYearDrops.GIFT_CAGE),
                owned.get(1),NewYearDrops.Drop.fixed(common)))NewYearDrops.grant(p,item);
        service.open(f.owner);
        slotColor(dialog(f),"pick/0",0xffe6d8);slotColor(dialog(f),"pick/1",0xffe6db);
        slotColor(dialog(f),"pick/2",0xffe6d8);slotColor(dialog(f),"pick/3",0xffe6db);
        click(f,"target",7);click(f,"pick",1);
        long seed=0;
        while(true){
            double roll=net.minecraft.util.RandomSource.create(seed).nextDouble();
            if(roll>=.8&&roll<.9)break;
            seed++;
        }
        f.owner.getRandom().setSeed(seed);click(f,"roll",0);
        require(NewYearDrops.count(p,NewYearDrops.GIFT_CAGE)==0&&!p.newYearUpgradePending.isEmpty(),"Q500 spent once");
        for(int tick=0;tick<100;tick++)service.tick();
        require(NewYearDrops.count(p,common)==2&&targets(dialog(f)).equals(firstPage)&&borders(dialog(f))==1,
                "90 percent payout keeps exact selected offer and page");
        service.left(f.owner);p.newYearDrops="[]";p.newYearUpgradeReceipt="";
    }
}
