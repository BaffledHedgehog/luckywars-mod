package me.skywars2.game;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.stream.Stream;
import me.skywars2.game.gui.NewDropCanvas;
import me.skywars2.game.gui.NewDropRoulette;
import me.skywars2.game.gui.NewDropUpgrader;
import me.skywars2.game.gui.SantofactIcons;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.skills.levelups.Santofact;
import me.skywars2.game.skills.levelups.SantofactMath;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.SimpleDialog;
import net.minecraft.server.dialog.action.CustomAll;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.dialog.input.NumberRangeInput;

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
        Stream<ActionButton> main=dialog instanceof SimpleDialog simple?simple.mainActions().stream()
                :dialog instanceof MultiActionDialog multi?multi.actions().stream():Stream.empty();
        var buttons=main
                .flatMap(b->b.action().stream()).<Identifier>mapMulti((action,ids)->{
                    if(action instanceof StaticAction fixed&&fixed.value() instanceof ClickEvent.Custom custom)ids.accept(custom.id());
                    if(action instanceof CustomAll custom)ids.accept(custom.id());
                });
        return Stream.concat(text,buttons).distinct();
    }
    static NewDropRoulette.Frame wheel(Dialog dialog) {
        String text=dialog.common().body().stream().filter(PlainMessage.class::isInstance)
                .map(PlainMessage.class::cast).map(b->b.contents().getString()).reduce("",String::concat);
        require(text.chars().filter(c->c==0xE400).count()==1,"exactly one center wheel");
        int sector=text.chars().filter(c->c>=0xE500&&c<=0xE668).findFirst().orElseThrow()-0xE500;
        var pointers=text.chars().filter(c->c>=0xE700&&c<0xE868).map(c->c-0xE700).boxed().toList();
        require(!pointers.isEmpty(),"at least one wheel pointer");
        return new NewDropRoulette.Frame(sector,pointers);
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
    private static Identifier action(WoolBucketChecks.Fixture f,String verb,int index) {
        return actions(dialog(f)).filter(a->a.getPath().endsWith("/"+verb+"/"+index)).findFirst()
                .orElseThrow(()->new IllegalStateException("Missing action "+verb+"/"+index+": "+actions(dialog(f)).toList()));
    }
    private static void click(WoolBucketChecks.Fixture f,Identifier id,CompoundTag payload) {
        f.client.listener.handleCustomClickAction(new ServerboundCustomClickActionPacket(id,Optional.ofNullable(payload)));
    }
    private static void click(WoolBucketChecks.Fixture f,String verb,int index) {
        click(f,action(f,verb,index),null);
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
        var mixedPage=List.of(42,48,49,50,51,52,4,6,38);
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
        require(targets(dialog(f)).equals(mixedPage),"five new epic rewards precede legendary items");
        for(int i=48;i<=52;i++)slotColor(dialog(f),"target/"+i,0xffe6da);
        click(f,"offers",5);
        require(targets(dialog(f)).equals(List.of(39,40,41,43,45,46,47,5)),"last legendary followed by the Q10000 request");
        for(int i=45;i<=47;i++)slotColor(dialog(f),"target/"+i,0xffe6db);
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
            require(targets(dialog(f)).equals(mixedPage),"left paging leaves offers unchanged");
        }
        require(count(dialog(f),"pick")==1,"last inventory window draws no empty item buttons");
        slotColor(dialog(f),"pick/0",0xffe6db);
        click(f,"pick",0);
        require(borders(dialog(f))==2&&targets(dialog(f)).equals(mixedPage)&&wheel(dialog(f)).sector()==324,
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

    private static NumberRangeInput.RangeInfo quantity(WoolBucketChecks.Fixture f) {
        var inputs=dialog(f).common().inputs();
        require(inputs.size()==1&&inputs.getFirst().key().equals("quantity"),"unique quantity input");
        return ((NumberRangeInput)inputs.getFirst().control()).rangeInfo();
    }

    /** Real slider payloads, result cues and the single durable journal for a whole stack. */
    static void batches(WoolBucketChecks.Fixture f) {
        var service=f.game.menus().newDrop();
        var p=f.game.players().get(f.owner.getUUID());
        var snapshot=new me.skywars2.game.match.checkpoints.MatchValueSnapshot(p);
        try {
            service.left(f.owner);p.newYearDrops="[]";p.newYearUpgradePending="";p.newYearUpgradeReceipt="";
            p.savedBuilds="[]";Arrays.fill(p.santofactSlots,null);
            var stack=new ArrayList<NewYearDrops.Drop>();
            for(int i=0;i<6;i++)stack.add(NewYearDrops.Drop.fixed(NewYearDrops.frameKind(1)));
            var crystal=NewYearDrops.Drop.artifact(Santofact.generate(new Random(517),5,t->SantofactIcons.supported(f.owner,t)));
            NewYearDrops.receiveMany(p,stack);NewYearDrops.grant(p,crystal);
            service.open(f.owner);click(f,"pick",0);click(f,"target",8);
            require(dialog(f).common().inputs().isEmpty()&&count(dialog(f),"bulk")==0,"new player has only single rolls");
            var forged=Identifier.parse(action(f,"roll",0).toString().replace("/roll/","/filter/"));
            var hidden=new CompoundTag();hidden.putFloat("quality",10);click(f,forged,hidden);require(count(dialog(f),"filter")==0,"hidden controls cannot be invoked by packet");
            service.left(f.owner);
            var receipt=new NewDropUpgrader.Receipt(java.util.UUID.randomUUID().toString(),crystal.id(),5,10,false,"",9);
            p.newYearUpgradeReceipt=new Gson().toJson(receipt);
            service.open(f.owner);click(f,"pick",0);click(f,"target",8);
            require(dialog(f).common().inputs().isEmpty()&&count(dialog(f),"bulk")==0,"nine completed rolls still locked");
            click(f,"roll",0);click(f,"close",0);
            var persisted=me.skywars2.game.players.PlayerStore.load().get(f.owner.getUUID());
            require(new Gson().fromJson(persisted.newYearUpgradeReceipt,NewDropUpgrader.Receipt.class).singles()==10,
                    "tenth single roll advances durable progress");
            service.open(f.owner);click(f,"pick",0);
            require(quantity(f).end()==5&&count(dialog(f),"bulk")==1,"both features unlock after ten single rolls");
            service.left(f.owner);p.newYearDrops="[]";
            // Actual pre-upgrade receipts have no singles field, including losses.
            p.newYearUpgradeReceipt=new Gson().toJson(new NewDropUpgrader.Receipt(receipt.token(),receipt.input(),5,10,false,"",null));
            NewYearDrops.receiveMany(p,stack);String inventory=p.newYearDrops;
            service.open(f.owner);click(f,"pick",0);click(f,"target",8);
            var range=quantity(f);
            require(range.start()==1&&range.end()==6&&range.step().orElseThrow()==1,"full integer stack range");
            click(f,"minus",0);
            require(quantity(f).initial().orElseThrow()==5&&p.newYearDrops.equals(inventory),"MAX-1 only selects");
            export(f,"quantity");
            var payload=new CompoundTag();
            for(float invalid:new float[]{0,7,2.5f,Float.NaN}){
                payload.putFloat("quantity",invalid);
                click(f,action(f,"roll",0),payload);
                require(p.newYearDrops.equals(inventory)&&p.newYearUpgradePending.isEmpty(),"malformed quantity rejected");
            }
            var roll=action(f,"roll",0);payload.putFloat("quantity",5);
            int cursor=f.client.packets().size();
            f.owner.getRandom().setSeed(1);click(f,roll,payload);
            var committed=p.newYearUpgradePending;
            var pending=new Gson().fromJson(committed,NewDropUpgrader.Pending.class);
            require(pending.size()==5&&NewYearDrops.read(p).equals(List.of(stack.getFirst())),"five distinct newest copies spent");
            require(me.skywars2.game.players.PlayerStore.load().get(f.owner.getUUID()).newYearUpgradePending.equals(committed),
                    "batch outcomes survive disk reload");
            click(f,roll,payload);require(committed.equals(p.newYearUpgradePending),"replay cannot consume last copy");
            var initial=wheel(dialog(f));
            require(initial.pointers().size()==5&&initial.equals(NewDropRoulette.frame(pending)),"five simultaneous pointers on one wheel");
            export(f,"batch");
            var expected=new ArrayList<>(NewYearDrops.read(p));
            for(int i=0;i<pending.size();i++)if(pending.roll(i).output()!=null)expected.add(pending.roll(i).output());
            int spins=0,results=0;
            for(int tick=0;tick<NewDropRoulette.duration(pending);tick++) {
                service.tick();
                if(tick==5)require(!wheel(dialog(f)).equals(initial),"batch wheel advances");
                int sounds=0;
                var packets=f.client.packets();
                for(var packet:SmokeVolumeChecks.flatten(packets.subList(cursor,packets.size()))) {
                    if(!(packet instanceof ClientboundSoundPacket sound))continue;
                    String path=sound.getSound().value().location().getPath();
                    if(path.startsWith("ui.new_drop.spin."))spins++;
                    if(!path.equals("ui.new_drop.loss")&&!path.equals("ui.new_drop.win"))continue;
                    require(++sounds==1&&sound.getVolume()>0&&sound.getVolume()<.75f,"staggered quieter result cues");
                    require(path.equals("ui.new_drop.win")==(pending.roll(results++).output()!=null),"cue matches frozen roll");
                }
                cursor=packets.size();
            }
            require(spins==1&&results==5&&p.newYearUpgradePending.isEmpty(),"one spin and one cue per outcome");
            require(NewYearDrops.read(p).equals(expected),"all frozen rewards granted once");
            click(f,roll,payload);require(NewYearDrops.read(p).equals(expected)&&p.newYearUpgradePending.isEmpty(),"stale roll after payout");
            qualityBatch(f,false);
            qualityBatch(f,true);
        } finally { service.left(f.owner);snapshot.restore(); }
    }

    private static void qualityBatch(WoolBucketChecks.Fixture f,boolean matchStart) {
        var service=f.game.menus().newDrop();var p=f.game.players().get(f.owner.getUUID());
        service.left(f.owner);p.newYearDrops="[]";
        var items=new ArrayList<NewYearDrops.Drop>();
        for(int q:List.of(1,2,4,8,999,1000))items.add(NewYearDrops.Drop.artifact(
                Santofact.generate(new Random(190+q),q,t->SantofactIcons.supported(f.owner,t))));
        items.add(NewYearDrops.Drop.fixed(NewYearDrops.frameKind(1)));
        NewYearDrops.receiveMany(p,items);
        p.santofactSlots[0]=items.get(0).id();
        p.savedBuilds="[{\"name\":\"saved\",\"santofacts\":[\""+items.get(1).id()+"\"]}]";
        String inventory=p.newYearDrops,saved=p.savedBuilds;
        service.open(f.owner);
        var controls=dialog(f).common().inputs();
        require(controls.size()==1&&controls.getFirst().key().equals("quality")&&count(dialog(f),"pick")>0
                &&count(dialog(f),"target")>0&&count(dialog(f),"filter")==1,"inline quality slider on main board");
        var range=((NumberRangeInput)controls.getFirst().control()).rangeInfo();
        require(range.start()==1&&range.end()==999&&range.step().orElseThrow()==1,"quality range 1..999");
        export(f,"quality-slider");
        click(f,"target",0);
        var payload=new CompoundTag();
        var choose=action(f,"filter",0);
        payload.putString("quality","8");click(f,choose,payload);
        for(float invalid:new float[]{-1,0,1000,7.5f,Float.NaN,Float.POSITIVE_INFINITY}){
            payload.putFloat("quality",invalid);click(f,choose,payload);
            require(action(f,"filter",0).equals(choose)&&p.newYearDrops.equals(inventory)&&count(dialog(f),"roll")==0,
                    "invalid threshold cannot select or spend");
        }
        payload.putFloat("quality",1);click(f,choose,payload);
        require(count(dialog(f),"roll")==0&&count(dialog(f),"pick")>0&&count(dialog(f),"filter")==1
                &&!action(f,"filter",0).equals(choose),"empty match stays on main board");
        payload.putFloat("quality",999);click(f,action(f,"filter",0),payload);
        require(count(dialog(f),"roll")==1&&borders(dialog(f))==4&&p.newYearDrops.equals(inventory),
                "maximum threshold includes Q999 and skips Q1000 and protected artifacts");
        click(f,"bulk",0);
        require(((NumberRangeInput)dialog(f).common().inputs().getFirst().control()).rangeInfo().initial().orElseThrow()==999,
                "editing the selection retains its threshold");
        payload.putFloat("quality",8);
        click(f,action(f,"filter",0),payload);
        export(f,"quality-group");
        double mean=(SantofactMath.chance(4,8)+SantofactMath.chance(8,16))/2;
        require(p.newYearDrops.equals(inventory)&&wheel(dialog(f)).sector()==NewDropRoulette.sector(mean),
                "inclusive preview uses mean of individual chances without spending");
        if(matchStart) {
            p.santofactSlots[0]=items.get(2).id();
            click(f,"roll",0);
            require(p.newYearDrops.equals(inventory)&&p.newYearUpgradePending.isEmpty(),"selection invalidated by new equipment");
            p.santofactSlots[0]=items.getFirst().id();
            click(f,action(f,"filter",0),payload);
        }
        var roll=action(f,"roll",0);f.owner.getRandom().setSeed(1);click(f,roll,null);
        var pending=new Gson().fromJson(p.newYearUpgradePending,NewDropUpgrader.Pending.class);
        var remaining=List.of(items.get(0),items.get(1),items.get(4),items.get(5),items.get(6));
        require(pending.size()==2&&NewYearDrops.read(p).equals(remaining)
                &&items.getFirst().id().equals(p.santofactSlots[0])&&saved.equals(p.savedBuilds),
                "equipped, saved, higher quality and non-artifact items protected");
        var expected=new ArrayList<>(remaining);
        for(int i=0;i<2;i++) {
            var part=pending.roll(i);
            require(part.input().equals(items.get(i+2).id())&&part.targetQuality()==2*items.get(i+2).quality(),
                    "x2 uses each individual quality");
            if(part.output()!=null)expected.add(part.output());
        }
        var close=action(f,"close",0);
        if(matchStart)require(service.finishBeforeMatch(),"match transition accepts committed series");
        else click(f,close,null);
        require(p.newYearUpgradePending.isEmpty()&&NewYearDrops.read(p).equals(expected),"close or start settles full batch");
        click(f,close,null);click(f,roll,null);service.joined(f.owner);service.tick();
        require(NewYearDrops.read(p).equals(expected)&&p.newYearUpgradePending.isEmpty(),"no replay after close or rejoin");
    }
}
