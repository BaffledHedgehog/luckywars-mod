package me.skywars2.game;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import eu.pb4.polymer.virtualentity.api.elements.EntityElement;
import eu.pb4.sgui.api.ClickType;
import eu.pb4.sgui.api.SguiUtils;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import me.skywars2.SkyWars2;
import me.skywars2.game.gui.GameMenus;
import me.skywars2.game.gui.LbcCases;
import me.skywars2.game.gui.NewDropUpgrader;
import me.skywars2.game.gui.SantofactIcons;
import me.skywars2.game.gui.LbcCosmetics;
import me.skywars2.game.items.loot.LbcDropRequests;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.skills.levelups.SantofactMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.network.protocol.game.ClientboundSwingAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Counted rewards, entitlement boundaries and the real packet-only cage lifecycle. */
public final class NewYearGiftChecks {
    private static final Gson JSON=new Gson();
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("New Year gift: "+why);}
    private static SimpleGui gui(WoolBucketChecks.Fixture f){return (SimpleGui)SguiUtils.getCurrentGui(f.owner);}
    private static Dialog dialog(WoolBucketChecks.Fixture f){
        var packet=f.client.packets().stream().filter(ClientboundShowDialogPacket.class::isInstance)
                .map(ClientboundShowDialogPacket.class::cast).toList().getLast();
        var buffer=io.netty.buffer.Unpooled.buffer();
        try{ClientboundShowDialogPacket.CONTEXT_FREE_STREAM_CODEC.encode(buffer,packet);
            return ClientboundShowDialogPacket.CONTEXT_FREE_STREAM_CODEC.decode(buffer).dialog().value();}
        finally{buffer.release();}
    }
    private static void click(WoolBucketChecks.Fixture f,String verb,int index){
        var id=NewDropGuiChecks.actions(dialog(f)).filter(a->a.getPath().endsWith("/"+verb+"/"+index)).findFirst()
                .orElseThrow(()->new IllegalStateException("Missing "+verb+"/"+index+": "+NewDropGuiChecks.actions(dialog(f)).toList()));
        net.minecraft.nbt.CompoundTag payload=null;
        if(verb.equals("roll")&&dialog(f).common().inputs().stream().anyMatch(input->input.key().equals("quantity"))){
            payload=new net.minecraft.nbt.CompoundTag();
            payload.putFloat("quantity",1f);
        }
        f.client.listener.handleCustomClickAction(new ServerboundCustomClickActionPacket(id,Optional.ofNullable(payload)));
    }
    private static boolean target(WoolBucketChecks.Fixture f,int index){
        return NewDropGuiChecks.actions(dialog(f)).anyMatch(a->a.getPath().endsWith("/target/"+index));
    }
    private static void lastOffers(WoolBucketChecks.Fixture f){
        // Winning the last request now leaves the Gingerbread page reachable and selected.
        if(target(f,46))click(f,"offers",4);
        for(int page=1;page<=4&&!target(f,4);page++)click(f,"offers",page);
    }
    private static void copies(Dialog dialog,int... expected) {
        var counts=NewDropGuiChecks.contents(dialog)
                .filter(c->c.getStyle().getClickEvent() instanceof net.minecraft.network.chat.ClickEvent.Custom action
                        &&action.id().getPath().contains("/pick/"))
                .map(c->((net.minecraft.network.chat.HoverEvent.ShowText)c.getStyle().getHoverEvent()).value())
                .flatMap(NewDropGuiChecks::components).map(c->c.getContents())
                .filter(net.minecraft.network.chat.contents.TranslatableContents.class::isInstance)
                .map(net.minecraft.network.chat.contents.TranslatableContents.class::cast)
                .filter(c->c.getKey().equals("skywars2.new_year.copy_count"))
                .mapToInt(c->Integer.parseInt(c.getArgs()[0].toString())).toArray();
        require(java.util.Arrays.equals(counts,expected)
                &&NewDropGuiChecks.actions(dialog).filter(id->id.getPath().contains("/pick/")).count()==expected.length,
                "one action per kind and exact hover counts: "+java.util.Arrays.toString(counts));
    }
    private static void stackedFrames(WoolBucketChecks.Fixture f) {
        var p=f.game.players().get(f.owner.getUUID());var service=f.game.menus().newDrop();
        var drops=new java.util.ArrayList<NewYearDrops.Drop>();
        String kind=NewYearDrops.frameKind(13);
        for(int i=0;i<123;i++) {
            drops.add(NewYearDrops.Drop.fixed(kind));
            if(i<2)drops.add(NewYearDrops.Drop.fixed(NewYearDrops.frameKind(14)));
            if(i<12)drops.add(NewYearDrops.Drop.fixed(NewYearDrops.DEATH_ANVIL));
        }
        drops.add(NewYearDrops.Drop.fixed(NewYearDrops.LEDALITY));
        p.newYearDrops=JSON.toJson(drops);p.newYearUpgradeReceipt="";
        var won=NewYearDrops.Drop.fixed(kind);
        p.newYearUpgradePending=JSON.toJson(new NewDropUpgrader.Pending(2,UUID.randomUUID().toString(),
                UUID.randomUUID().toString(),10,10,won,99));
        service.joined(f.owner);service.open(f.owner);service.tick();
        for(int pass=0;pass<2;pass++) {
            var view=dialog(f);copies(view,124,2,12,1);
            require(NewDropGuiChecks.actions(view).noneMatch(id->id.getPath().contains("/page/")),
                    "duplicate frames never consume pages");
            var cell=NewDropGuiChecks.contents(view).filter(c->c.getStyle().getClickEvent() instanceof
                    net.minecraft.network.chat.ClickEvent.Custom action&&action.id().getPath().endsWith("/pick/0")).findFirst().orElseThrow();
            require(cell.getString().contains("\ue301\ue302\ue304")&&cell.getString().contains("\ue017"),
                    "new copy highlights original cell with 124 badge, including after reconnect");
            if(pass==0){NewDropGuiChecks.export(f,"stacks");service.left(f.owner);service.open(f.owner);}
        }
        click(f,"pick",0);lastOffers(f);click(f,"target",4);
        // Force a loss on interleaved copies. The next click must use a fresh
        // capability and debit another copy without a second pick or target.
        long seed=0;
        while(net.minecraft.util.RandomSource.create(seed).nextDouble()<SantofactMath.chance(10,500))seed++;
        f.owner.getRandom().setSeed(seed);click(f,"roll",0);
        require(NewYearDrops.count(p,kind)==123&&NewYearDrops.find(p,drops.getFirst().id())!=null
                &&NewYearDrops.find(p,won.id())==null,"newest copy spent, original slot retained");
        for(int tick=0;tick<100&&!p.newYearUpgradePending.isEmpty();tick++)service.tick();
        var lost=dialog(f);copies(lost,123,2,12,1);
        require(NewDropGuiChecks.contents(lost).anyMatch(c->c.getStyle().getClickEvent() instanceof
                net.minecraft.network.chat.ClickEvent.Custom action&&action.id().getPath().endsWith("/pick/0")
                &&c.getString().contains("\ue111")),"surviving stack stays selected at index zero");
        NewDropGuiChecks.export(f,"retry");
        click(f,"roll",0);
        var retry=JSON.fromJson(p.newYearUpgradePending,NewDropUpgrader.Pending.class);
        require(retry.targetQuality()==500&&NewYearDrops.count(p,kind)==122,"retry uses the same target and a new debit");
        require(service.finishBeforeMatch(),"stacked frame roll settled");
        service.left(f.owner);p.newYearDrops="[]";p.newYearUpgradeReceipt="";
    }
    @SuppressWarnings("unchecked")
    private static LbcCases.Token gift(WoolBucketChecks.Fixture f,long seed)throws Exception{
        var method=LbcCases.class.getDeclaredMethod("materialize",net.minecraft.server.level.ServerPlayer.class,String.class,long.class);
        method.setAccessible(true);
        return ((List<LbcCases.Token>)method.invoke(f.game.cases(),f.owner,"lbc:new_year/gift_cage",seed)).getFirst();
    }
    private static void seasonalSources(WoolBucketChecks.Fixture f) {
        var config=f.game.config();
        boolean winter=config.eventNewYear,halloween=config.eventHalloween;
        try {
            for(int season=0;season<4;season++) {
                config.eventNewYear=(season&1)!=0;
                config.eventHalloween=(season&2)!=0;
                String model=config.eventNewYear?"lbc:locked_case_new_year":
                        config.eventHalloween?"lbc:locked_case_halloween":"lbc:locked_case_pandora";
                for(var page:List.of(GameMenus.Page.COSMETIC_SUFFIXES,GameMenus.Page.COSMETIC_SUFFIXES_NEXT,
                        GameMenus.Page.COSMETIC_CAGES)) {
                    boolean exclusive=page==GameMenus.Page.COSMETIC_CAGES;
                    String key=config.eventNewYear?"skywars2.new_year.from_santa":config.eventHalloween?
                            (exclusive?"skywars2.new_year.not_halloween":"open_case_halloween"):
                            (exclusive?"skywars2.new_year.not_pandora":"open_case_pandora");
                    int slot=exclusive?22:0;
                    f.game.menus().open(f.owner,page);
                    var item=gui(f).getGuiElement(slot).getItemStack();
                    require(Identifier.parse(model).equals(item.get(DataComponents.ITEM_MODEL)),page+" model "+model);
                    require(item.get(DataComponents.LORE).lines().getLast().getContents() instanceof
                            net.minecraft.network.chat.contents.TranslatableContents tr && tr.getKey().equals(key),page+" source "+key);
                    f.client.packets().clear();
                    gui(f).click(slot,ClickType.MOUSE_RIGHT,ContainerInput.PICKUP);
                    require(SmokeVolumeChecks.flatten(f.client.packets()).stream().anyMatch(pkt ->
                            pkt instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket msg
                            && msg.content().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tr
                            && tr.getKey().equals(key)),page+" right click "+key);
                }
            }
        } finally {config.eventNewYear=winter;config.eventHalloween=halloween;}
    }

    private static void storageAndMenus(WoolBucketChecks.Fixture f)throws Exception{
        var game=f.game;var p=game.players().get(f.owner.getUUID());var service=game.menus().newDrop();
        p.newYearDrops="[]";p.newYearUpgradePending="";p.casePending="";p.cage=0;
        seasonalSources(f);
        game.config().eventNewYear=false;game.menus().open(f.owner,GameMenus.Page.CASES);
        require(gui(f).getGuiElement(5)==null,"off-event empty upgrader hidden");
        game.config().eventNewYear=true;game.menus().open(f.owner,GameMenus.Page.CASES);
        require(gui(f).getGuiElement(5)!=null,"during event empty hint remains");
        var snow=gui(f).getGuiElement(4).getItemStack().get(DataComponents.LORE).lines();
        require(snow.stream().anyMatch(c->c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tr
                &&tr.getKey().equals("case_new_year.lore")&&c.getStyle().getColor()!=null&&c.getStyle().getColor().getValue()==0xffffff),
                "Santa snow lore stays white outside the reward shader marker range");
        require(SantofactIcons.number(10000).equals("10000")&&SantofactIcons.number(0.000012345).equals("0.00001235")
                &&SantofactIcons.number(-0.000002).equals("-0.000002")&&SantofactIcons.number(0).equals("0"),
                "plain decimal qualities, chances and signed effects");
        game.menus().open(f.owner,GameMenus.Page.COSMETIC_CAGES);
        var locked=gui(f).getGuiElement(22).getItemStack();
        require(Identifier.parse("lbc:locked_case_new_year").equals(locked.get(DataComponents.ITEM_MODEL)),"next slot22 has authored ice lock");
        require(locked.getHoverName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                &&text.getKey().equals("gui.locked1"),"same ordinary locked title as Santofacts");
        require(locked.get(DataComponents.LORE).lines().getFirst().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                &&text.getKey().equals("skywars2.new_year.from_santa"),"Santa source description");
        require(!game.items().cosmetics().unlocked(f.owner,LbcCosmetics.Kind.CAGE,21),"no ranked/debug bypass for unowned counted cage");
        var a=NewYearDrops.Drop.giftCage();var b=NewYearDrops.Drop.giftCage();
        NewYearDrops.grant(p,a);NewYearDrops.grant(p,b);
        require(!a.id().equals(b.id())&&a.quality()==500&&NewYearDrops.count(p,NewYearDrops.GIFT_CAGE)==2,"copies have independent identities and quality500");
        game.menus().open(f.owner,GameMenus.Page.COSMETIC_CAGES);
        require(gui(f).getGuiElement(22).getItemStack().getCount()==2,"owned cosmetic exposes accumulated count");
        gui(f).click(22,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        require(p.cage==21&&game.items().cosmetics().unlocked(f.owner,LbcCosmetics.Kind.CAGE,21),"actual menu selects owned gift cage");
        require(Boolean.TRUE.equals(gui(f).getGuiElement(22).getItemStack().get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE)),"shared selection renderer marks owned gift");
        game.config().eventNewYear=false;game.menus().open(f.owner,GameMenus.Page.CASES);
        require(gui(f).getGuiElement(5)!=null,"owned gift retains upgrader outside event");
        f.owner.closeContainer();service.open(f.owner);
        copies(dialog(f),2);
        click(f,"pick",0);lastOffers(f);require(target(f,4)&&target(f,52),"gift and epic postfixes on page four");
        click(f,"offers",5);require(target(f,5)&&target(f,45),"legendary postfix and request on final page");
        require(Math.abs(SantofactMath.chance(500,10000)-.8*501/10001)<1e-12,"request10000 exact odds, no1000 clamp");
        for(int id=4;id<=6;id++){
            var request=NewYearDrops.Drop.request(id);boolean rejected=false;
            try{NewYearDrops.grant(p,request);}catch(IllegalArgumentException expected){rejected=true;}
            require(rejected&&!request.depositable(),"requests never enter counted/deposit inventory");
            NewYearDrops.receive(p,request);
        }
        service.left(f.owner);service.open(f.owner);click(f,"pick",0);
        lastOffers(f);click(f,"offers",5);
        require(!target(f,5)&&target(f,46)&&LbcDropRequests.availableNewYear(f.owner,p).isEmpty(),
                "after all three requests the final page keeps its legendary rewards without the request");
        service.left(f.owner);
        p.savedBuilds="[{\"name\":\"gift\",\"cage\":21,\"future\":7},{\"name\":\"other\",\"cage\":17}]";
        NewYearDrops.replace(p,a.id(),null);require(p.cage==21,"remaining copy preserves equipped cage");
        NewYearDrops.replace(p,b.id(),null);
        var builds=JsonParser.parseString(p.savedBuilds).getAsJsonArray();
        require(p.cage==0&&builds.get(0).getAsJsonObject().get("cage").getAsInt()==0
                &&builds.get(0).getAsJsonObject().get("future").getAsInt()==7
                &&builds.get(1).getAsJsonObject().get("cage").getAsInt()==17,"last deposit clears selected/saved gift only");
    }
    private static long rollSeed(double target,boolean success){
        double chance=SantofactMath.chance(500,target);
        for(long seed=0;seed<100000;seed++)
            if((net.minecraft.util.RandomSource.create(seed).nextDouble()<chance)==success)return seed;
        throw new IllegalStateException("No deterministic Q500 roll for "+target);
    }
    private static void suffix(WoolBucketChecks.Fixture f) {
        var game=f.game;var p=game.players().get(f.owner.getUUID());var service=game.menus().newDrop();
        p.suffix=0;game.menus().open(f.owner,GameMenus.Page.COSMETIC_SUFFIXES);
        gui(f).click(26,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        for(int i=0;i<5;i++)require(gui(f).getGuiElement(i)!=null,"existing suffix on second page "+i);
        var locked=gui(f).getGuiElement(5).getItemStack();
        require(Identifier.parse("lbc:locked_case_new_year").equals(locked.get(DataComponents.ITEM_MODEL))
                &&locked.get(DataComponents.LORE).lines().getFirst().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents source
                &&source.getKey().equals("skywars2.new_year.from_santa"),"ice lock and source for Igor");
        gui(f).click(5,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        require(p.suffix==0&&!game.items().cosmetics().unlocked(f.owner,LbcCosmetics.Kind.SUFFIX,30),"locked postfix cannot be equipped");
        f.owner.closeContainer();
        NewYearDrops.grant(p,NewYearDrops.Drop.giftCage());
        service.open(f.owner);click(f,"pick",0);lastOffers(f);click(f,"offers",5);click(f,"target",45);
        f.owner.getRandom().setSeed(rollSeed(500,true));click(f,"roll",0);service.left(f.owner);
        require(NewYearDrops.count(p,NewYearDrops.IGOR)==1&&NewYearDrops.count(p,NewYearDrops.GIFT_CAGE)==0,
                "winning target 45 replaces a gift with Igor");
        NewYearDrops.receive(p,NewYearDrops.Drop.fixed(NewYearDrops.IGOR));
        game.menus().open(f.owner,GameMenus.Page.COSMETIC_SUFFIXES_NEXT);
        var owned=gui(f).getGuiElement(5).getItemStack();
        var title=owned.get(DataComponents.CUSTOM_NAME);
        require(owned.getCount()==2&&Identifier.parse("skywars2:new_year_suffix_30").equals(owned.get(DataComponents.ITEM_MODEL))
                &&title.getStyle().getColor().getValue()==0xff5555&&!title.getStyle().isItalic()
                &&title.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents label
                &&label.getKey().equals("skywars2.new_year.suffix_30.name"),"counted legendary suffix, animated model and title");
        gui(f).click(5,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        require(p.suffix==30&&game.items().cosmetics().unlocked(f.owner,LbcCosmetics.Kind.SUFFIX,30)
                &&Boolean.TRUE.equals(gui(f).getGuiElement(5).getItemStack().get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE)),
                "owned Igor uses the standard selection marker");
        f.owner.closeContainer();
        p.savedBuilds="[{\"name\":\"Igor\",\"suffix\":30},{\"name\":\"Trophy\",\"suffix\":29}]";
        long loss=rollSeed(1000,false);
        for(int remaining=1;remaining>=0;remaining--){
            service.open(f.owner);copies(dialog(f),remaining+1);
            require(NewDropGuiChecks.contents(dialog(f)).anyMatch(c->c.getString().equals("\uE029")
                    &&c.getStyle().getColor().getValue()==0xFEBA01),"animated suffix deposit glyph");
            click(f,"pick",0);click(f,"target",0);f.owner.getRandom().setSeed(loss);click(f,"roll",0);service.left(f.owner);
            var builds=JsonParser.parseString(p.savedBuilds).getAsJsonArray();
            require(NewYearDrops.count(p,NewYearDrops.IGOR)==remaining&&p.suffix==30*remaining
                    &&builds.get(0).getAsJsonObject().get("suffix").getAsInt()==p.suffix
                    &&builds.get(1).getAsJsonObject().get("suffix").getAsInt()==29,
                    "only spending the last copy clears current and saved Igor selections");
        }
        p.newYearDrops="[]";p.newYearUpgradeReceipt="";
    }

    private static void gingerbread(WoolBucketChecks.Fixture f)throws Exception{
        var game=f.game;var p=game.players().get(f.owner.getUUID());var service=game.menus().newDrop();
        p.winEffect=0;
        game.menus().open(f.owner,GameMenus.Page.COSMETIC_WINS);
        var locked=gui(f).getGuiElement(3).getItemStack();
        require(Identifier.parse("lbc:locked_case_new_year").equals(locked.get(DataComponents.ITEM_MODEL))
                &&locked.get(DataComponents.LORE).lines().getFirst().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents source
                &&source.getKey().equals("skywars2.new_year.from_santa"),"Gingerbread ice lock and Santa source");
        gui(f).click(3,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        require(p.winEffect==0&&!game.items().cosmetics().unlocked(f.owner,LbcCosmetics.Kind.WIN,4),"unowned victory blocked");
        f.owner.closeContainer();
        NewYearDrops.grant(p,NewYearDrops.Drop.giftCage());
        service.open(f.owner);click(f,"pick",0);lastOffers(f);click(f,"offers",5);click(f,"target",46);
        f.owner.getRandom().setSeed(rollSeed(500,true));click(f,"roll",0);service.left(f.owner);
        require(NewYearDrops.count(p,NewYearDrops.GINGERBREAD)==1&&NewYearDrops.count(p,NewYearDrops.GIFT_CAGE)==0,
                "winning target 46 grants the victory effect");
        NewYearDrops.receive(p,NewYearDrops.Drop.fixed(NewYearDrops.GINGERBREAD));
        game.menus().open(f.owner,GameMenus.Page.COSMETIC_WINS);
        var owned=gui(f).getGuiElement(3).getItemStack();
        var title=owned.get(DataComponents.CUSTOM_NAME);
        require(owned.getCount()==2&&Identifier.parse("lbc:gingerbread").equals(owned.get(DataComponents.ITEM_MODEL))
                &&title.getStyle().getColor().getValue()==0xff5555&&!title.getStyle().isItalic(),
                "counted legendary victory icon in fourth slot");
        gui(f).click(3,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        require(p.winEffect==4&&game.items().cosmetics().unlocked(f.owner,LbcCosmetics.Kind.WIN,4)
                &&Boolean.TRUE.equals(gui(f).getGuiElement(3).getItemStack().get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE)),
                "owned Gingerbread selected");
        gui(f).click(25,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        require(p.winEffect==0,"victory reset still works");
        gui(f).click(3,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        f.owner.closeContainer();
        var capture=me.skywars2.game.gui.builds.GameBuilds.class.getDeclaredMethod("capture",net.minecraft.server.level.ServerPlayer.class,String.class);
        capture.setAccessible(true);
        var build=(me.skywars2.game.gui.builds.GameBuilds.Build)capture.invoke(game.menus().builds(),f.owner,"Gingerbread");
        require(build.winEffect()==4,"build captures selected victory");
        p.savedBuilds=JSON.toJson(new Object[]{build});
        for(int remaining=1;remaining>=0;remaining--){
            service.open(f.owner);copies(dialog(f),remaining+1);
            require(NewDropGuiChecks.contents(dialog(f)).anyMatch(c->c.getString().equals("\uE02A")),"victory deposit glyph");
            click(f,"pick",0);click(f,"target",0);f.owner.getRandom().setSeed(rollSeed(1000,false));
            click(f,"roll",0);service.left(f.owner);
            var stored=JsonParser.parseString(p.savedBuilds).getAsJsonArray().get(0).getAsJsonObject();
            require(NewYearDrops.count(p,NewYearDrops.GINGERBREAD)==remaining&&p.winEffect==4*remaining
                    &&stored.get("winEffect").getAsInt()==p.winEffect,
                    "only spending the last copy clears selected and saved victory");
        }
        p.newYearDrops="[]";p.newYearUpgradeReceipt="";
    }

    private static void newCosmetics(WoolBucketChecks.Fixture f) {
        var game=f.game;var p=game.players().get(f.owner.getUUID());
        var cosmetics=game.items().cosmetics();
        var kinds=List.of(NewYearDrops.DEATH_BAFLED,NewYearDrops.SPIRAL,NewYearDrops.GOLEM,
                NewYearDrops.FISH,NewYearDrops.SOB,NewYearDrops.CORRECTION);
        var models=List.of("minecraft:dirt","minecraft:brown_dye","lbc:poop_ball","skywars2:new_year_suffix_31",
                "skywars2:new_year_suffix_32","skywars2:new_year_suffix_33");
        p.killSound=p.winEffect=p.suffix=0;
        for(int i=0;i<kinds.size();i++){
            var kind=kinds.get(i);
            var category=i==0?LbcCosmetics.Kind.SOUND:i<3?LbcCosmetics.Kind.WIN:LbcCosmetics.Kind.SUFFIX;
            var page=i==0?GameMenus.Page.COSMETIC_SOUNDS:i<3?GameMenus.Page.COSMETIC_WINS:GameMenus.Page.COSMETIC_SUFFIXES_NEXT;
            int id=List.of(17,5,6,31,32,33).get(i);
            int slot=id-(i<3?1:25);
            game.menus().open(f.owner,page);
            require(Identifier.parse("lbc:locked_case_new_year").equals(gui(f).getGuiElement(slot).getItemStack().get(DataComponents.ITEM_MODEL)),
                    "seasonal ice lock "+kind);
            gui(f).click(slot,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
            require(cosmetics.choice(f.owner,category)==0,"locked choice blocked "+kind);
            var first=NewYearDrops.Drop.fixed(kind);var second=NewYearDrops.Drop.fixed(kind);
            NewYearDrops.grant(p,first);NewYearDrops.grant(p,second);
            game.menus().open(f.owner,page);
            var stack=gui(f).getGuiElement(slot).getItemStack();var title=stack.get(DataComponents.CUSTOM_NAME);
            require(stack.getCount()==2&&Identifier.parse(models.get(i)).equals(stack.get(DataComponents.ITEM_MODEL))
                    &&!title.getStyle().isItalic()&&title.getStyle().getColor().getValue()==(i==0?0xff5555:0xff55ff),
                    "counted seasonal icon, rarity and title "+kind);
            gui(f).click(slot,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
            require(cosmetics.choice(f.owner,category)==id,"native selection "+kind);
            if(i>=3)require(!LbcCosmetics.suffix(id).getString().isBlank(),"suffix glyph "+kind);
            f.owner.closeContainer();
            NewYearDrops.replace(p,first.id(),null);
            require(cosmetics.choice(f.owner,category)==id,"remaining copy preserves choice "+kind);
            NewYearDrops.replace(p,second.id(),null);
            require(p.killSound==0&&p.winEffect==0&&p.suffix==0,"final copy retires choice "+kind);
        }
    }

    private static void payouts(WoolBucketChecks.Fixture f)throws Exception{
        var game=f.game;var p=game.players().get(f.owner.getUUID());var cases=game.cases();
        p.newYearDrops="[]";p.casePending="";int coins=p.coins,memcoins=p.memcoins;
        for(int n=0;n<2;n++){
            var token=gift(f,501+n);require(token.seasonal()!=null&&token.seasonal().quality()==500,"native gift leaf freezes full reward");
            var strip=new java.util.ArrayList<>(Collections.nCopies(27,token));
            var compensate=LbcCases.class.getDeclaredMethod("compensate",net.minecraft.server.level.ServerPlayer.class,
                    me.skywars2.game.players.PlayerStore.Profile.class,List.class,int.class);
            compensate.setAccessible(true);compensate.invoke(cases,f.owner,p,strip,4);
            require(strip.stream().allMatch(t->t.equals(token)),"owned gift copies survive native duplicate compensation");
            var payout=new LbcCases.Payout("new_year_drop:"+JSON.toJson(token.seasonal()),0,0,"skywars2.new_year.received",true);
            p.casePending=JSON.toJson(new LbcCases.Pending(2,4,Collections.nCopies(27,token),24,0,payout,false));
            cases.onJoin(f.owner);cases.tick();
            require(NewYearDrops.count(p,NewYearDrops.GIFT_CAGE)==n+1&&p.coins==coins&&p.memcoins==memcoins,"repeat gift pays copy, never coins");
            cases.onLeave(f.owner);cases.onJoin(f.owner);cases.tick();
            require(NewYearDrops.count(p,NewYearDrops.GIFT_CAGE)==n+1,"paid gift journal replay idempotent");
            cases.onLeave(f.owner);p.casePending="";
        }
        // Accept an actual Q10000 offer, with the only remaining request identity6.
        p.legacyUnlocks.remove(LbcDropRequests.earnedKey(6));
        p.revokedLegacyUnlocks.add(LbcDropRequests.earnedKey(6));
        me.skywars2.game.gui.loadouts.LbcSourceUnlocks.publish(f.owner,p);
        var service=game.menus().newDrop();var input=NewYearDrops.read(p).getLast();
        service.open(f.owner);click(f,"pick",0);lastOffers(f);click(f,"offers",5);click(f,"target",5);
        long seed=0;while(net.minecraft.util.RandomSource.create(seed).nextDouble()>=SantofactMath.chance(500,10000)&&seed<100000)seed++;
        require(seed<100000,"bounded winning native RNG seed");f.owner.getRandom().setSeed(seed);click(f,"roll",0);
        var pending=JSON.fromJson(p.newYearUpgradePending,NewDropUpgrader.Pending.class);
        require(pending!=null&&pending.targetQuality()==10000&&pending.output()!=null&&pending.output().requestId()==6
                &&NewYearDrops.find(p,input.id())==null,"real action debits gift and freezes only unowned request6");
        require(me.skywars2.game.players.PlayerStore.load().get(f.owner.getUUID()).newYearUpgradePending.equals(p.newYearUpgradePending),"accepted request journal survives disk reload");
        require(game.menus().newDrop().finishBeforeMatch(),"start settles frozen request immediately");
        require(p.newYearUpgradePending.isEmpty()&&p.legacyUnlocks.contains(LbcDropRequests.earnedKey(6))
                &&NewYearDrops.count(p,NewYearDrops.GIFT_CAGE)==1&&NewYearDrops.read(p).stream().noneMatch(d->d.kind().equals(NewYearDrops.REQUEST)),"request is entitlement, not a counted reward");
        require(game.menus().newDrop().finishBeforeMatch()&&NewYearDrops.read(p).size()==1,"repeated start cannot grant twice");
        // A failed last-copy debit must restore ownership, current selection and saved builds together.
        p.cage=21;p.savedBuilds="[{\"name\":\"gift\",\"cage\":21}]";
        String inventory=p.newYearDrops,builds=p.savedBuilds;
        service.open(f.owner);click(f,"pick",0);lastOffers(f);click(f,"target",4);
        var temporary=java.nio.file.Path.of("config/luckywars/players.json.tmp");java.nio.file.Files.createDirectory(temporary);
        try{click(f,"roll",0);require(p.newYearDrops.equals(inventory)&&p.cage==21&&p.savedBuilds.equals(builds)&&p.newYearUpgradePending.isEmpty(),"failed final-copy debit atomically restores inventory/cage/builds");}
        finally{java.nio.file.Files.deleteIfExists(temporary);service.left(f.owner);}
    }
    private static void scene(WoolBucketChecks.Fixture f){
        var game=f.game;var p=game.players().get(f.owner.getUUID());p.cage=21;
        var feet=BlockPos.containing(f.home);f.move(f.owner,Vec3.atBottomCenterOf(feet));
        for(int y=-2;y<=4;y++)for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)f.set(feet.offset(x,y,z),Blocks.AIR.defaultBlockState());
        for(int y=-1;y<=3;y++)for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)
            if(Math.abs(x)+Math.abs(z)==1||y==-1&&x==0&&z==0)f.set(feet.offset(x,y,z),Blocks.GLASS.defaultBlockState());
        game.items().cosmetics().cage(f.owner,f.level,feet,1);
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)require(f.level.getBlockState(feet.offset(x,-1,z)).is(Blocks.SNOW_BLOCK),"complete3x3 snow floor");
        for(int y=0;y<=3;y++)for(var d:List.of(new BlockPos(-1,0,0),new BlockPos(1,0,0),new BlockPos(0,0,-1),new BlockPos(0,0,1)))
            require(f.level.getBlockState(feet.offset(d).above(y)).is(Blocks.BARRIER),"exact Barrier17 cardinal walls");
        var scenes=game.items().cosmetics().giftCages().views();require(scenes.size()==1,"one scene per owner");
        var holder=scenes.getFirst();require(holder.getElements().size()==4&&holder.getAttachment().shouldTick(),"four virtual models with animation clock");
        var rng=new java.util.Random(f.owner.getUUID().getLeastSignificantBits()^feet.asLong()^game.items().epoch().hashCode());
        var variants=new java.util.ArrayList<>(List.of(1,2,3,4,5,6));
        Collections.shuffle(variants,rng);
        var expectedScales=new java.util.HashMap<Integer,Double>();
        for(var element:holder.getElements()){
            require(element instanceof EntityElement<?>,"native pairing element");
            var body=(Mannequin)((EntityElement<?>)element).entity();
            require(f.level.getEntity(body.getId())==null&&body.noPhysics,"unregistered mannequins cannot collide or hurt");
            require(body.getMainHandItem().isEmpty()&&body.getOffhandItem().isEmpty(),"empty hands");
            var original=game.items().summons().cunnyDecoration(f.level,variants.get(expectedScales.size()));
            double scale=original.getAttributeValue(Attributes.SCALE);
            require(scale<1&&body.getAttributeValue(Attributes.SCALE)==scale,"mannequin preserves its costume scale");
            expectedScales.put(body.getId(),scale);
            for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET))
                require(!body.getItemBySlot(slot).isEmpty(),"preserved costume "+slot);
            var direction=f.owner.getEyePosition().subtract(body.getEyePosition()).normalize();
            require(body.getLookAngle().dot(direction)>.99,"each appearance faces owner eyes at spawn");
        }
        holder.startWatching(f.owner);holder.startWatching(f.other);
        require(SmokeVolumeChecks.flatten(f.client.packets()).stream()
                .filter(net.minecraft.network.protocol.game.ClientboundAddEntityPacket.class::isInstance)
                .map(net.minecraft.network.protocol.game.ClientboundAddEntityPacket.class::cast)
                .filter(packet->holder.getEntityIds().contains(packet.getId())).count()==4,"actual native pairing sends four model bodies to viewer");
        for(var viewer:List.of(f.client,f.audience)){
            var received=new java.util.HashMap<Integer,Double>();
            for(var packet:SmokeVolumeChecks.flatten(viewer.packets()))
                if(packet instanceof ClientboundUpdateAttributesPacket attrs&&expectedScales.containsKey(attrs.getEntityId()))
                    for(var attr:attrs.getValues())if(attr.attribute().is(Attributes.SCALE))
                        received.put(attrs.getEntityId(),attr.base());
            require(received.equals(expectedScales),"all four costume scales reach the viewer during pairing");
        }
        for(int tick=1;tick<=60;tick++){
            f.client.packets().clear();f.audience.packets().clear();
            holder.tick();
            var expected=new java.util.ArrayList<Integer>();
            if(tick%3==0)for(int id:holder.getEntityIds())if(rng.nextInt(10)<3)expected.add(id);
            for(var viewer:List.of(f.client,f.audience)){
                var swings=SmokeVolumeChecks.flatten(viewer.packets()).stream()
                        .filter(ClientboundSwingAnimationPacket.class::isInstance)
                        .map(ClientboundSwingAnimationPacket.class::cast)
                        .filter(s->s.hand()==InteractionHand.MAIN_HAND&&s.animation().equals(SwingAnimation.DEFAULT))
                        .map(ClientboundSwingAnimationPacket::entityId).toList();
                require(swings.equals(expected),"viewer receives independent 30% swings every third tick "+tick);
            }
        }
        game.maps().cages(false);
        require(game.items().cosmetics().giftCages().views().isEmpty()&&holder.getAttachment()==null,"normal cage removal destroys scene and attachment");
        game.maps().cages(false);require(game.items().cosmetics().giftCages().views().isEmpty(),"idempotent cleanup");
    }
    public static void run(GameController game){
        var profiles=game.players().checkpointProfiles();boolean event=game.config().eventNewYear;
        var stage=game.stage();
        try(var f=new WoolBucketChecks.Fixture(game,false)){
            var sf=GameController.class.getDeclaredField("stage");sf.setAccessible(true);
            var rf=GameController.class.getDeclaredField("lobbyReady");rf.setAccessible(true);boolean ready=rf.getBoolean(game);
            var flags=new java.util.LinkedHashMap<net.minecraft.advancements.AdvancementHolder,Boolean>();
            try{
                for(int id=1;id<=6;id++)for(var key:List.of(LbcDropRequests.earnedKey(id),LbcDropRequests.fulfilledKey(id))){
                    var flag=java.util.Objects.requireNonNull(game.server().getAdvancements().get(Identifier.parse(key)));
                    flags.put(flag,f.owner.getAdvancements().getOrStartProgress(flag).isDone());
                    for(var criterion:flag.value().criteria().keySet())f.owner.getAdvancements().revoke(flag,criterion);
                }
                f.prepareParticipants();sf.set(game,GameController.Stage.LOBBY);rf.setBoolean(game,true);
                var p=game.players().get(f.owner.getUUID());p.legacyUnlocks.removeIf(LbcDropRequests::requestFlag);
                storageAndMenus(f);game.config().eventNewYear=true;stackedFrames(f);suffix(f);gingerbread(f);newCosmetics(f);payouts(f);scene(f);
            }finally{
                game.menus().newDrop().left(f.owner);game.cases().onLeave(f.owner);f.owner.closeContainer();
                for(var entry:flags.entrySet())for(var criterion:entry.getKey().value().criteria().keySet()){
                    if(entry.getValue())f.owner.getAdvancements().award(entry.getKey(),criterion);
                    else f.owner.getAdvancements().revoke(entry.getKey(),criterion);
                }
                game.maps().cages(false);sf.set(game,stage);rf.setBoolean(game,ready);
            }
        }catch(Exception failure){throw new IllegalStateException("Native counted seasonal rewards",failure);}
        finally{game.config().eventNewYear=event;game.players().restoreProfiles(profiles);
            try{game.players().saveAtomic();}catch(java.io.IOException failure){throw new IllegalStateException("Restore gift profiles",failure);}}
        SkyWars2.LOGGER.info("[check] PASS new-year-gift (native counted copies/slot22 lock and selection/off-event gates/frozen repeat payouts/Q10000 request settlement/last-copy build cleanup/3x3 snow and Barrier17/four empty-handed mannequins/eye-facing/animation packets/removal)");
    }
}
