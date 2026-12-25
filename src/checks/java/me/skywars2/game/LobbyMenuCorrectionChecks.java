package me.skywars2.game;

import eu.pb4.sgui.api.ClickType;
import eu.pb4.sgui.api.SguiUtils;
import eu.pb4.sgui.api.gui.SimpleGui;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import me.skywars2.SkyWars2;
import me.skywars2.game.entities.mobs.summons.LbcChristmasSnowman;
import me.skywars2.game.gui.GameMenus;
import me.skywars2.game.gui.OriginalGuiDesign;
import me.skywars2.game.gui.SantofactIcons;
import me.skywars2.game.gui.loadouts.LbcLoadouts;
import me.skywars2.game.match.checkpoints.MatchValueSnapshot;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.skills.levelups.Santofact;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Actual lobby entry boundaries, authored locks, paged kits and native dialog input. */
public final class LobbyMenuCorrectionChecks {
    private LobbyMenuCorrectionChecks() {}
    private static void require(boolean value,String reason) {
        if(!value)throw new IllegalStateException("Lobby corrections: "+reason);
    }
    private static SimpleGui gui(WoolBucketChecks.Fixture f) {
        return (SimpleGui)Objects.requireNonNull(SguiUtils.getCurrentGui(f.owner));
    }
    private static void open(WoolBucketChecks.Fixture f,GameMenus.Page page) {f.game.menus().open(f.owner,page);}
    private static void click(WoolBucketChecks.Fixture f,int slot,ClickType type) {
        gui(f).click(slot,type,ContainerInput.PICKUP);
    }
    private static AdvancementHolder advancement(WoolBucketChecks.Fixture f,String id) {
        return Objects.requireNonNull(f.game.server().getAdvancements().get(Identifier.parse(id)),"real advancement "+id);
    }
    private static void progress(WoolBucketChecks.Fixture f,String id,boolean done) {
        var advancement=advancement(f,id);
        for(var criterion:advancement.value().criteria().keySet()) {
            if(done)f.owner.getAdvancements().award(advancement,criterion);
            else f.owner.getAdvancements().revoke(advancement,criterion);
        }
    }
    private static MultiActionDialog dialog(WoolBucketChecks.Fixture f) {
        var packet=f.client.packets().stream().filter(ClientboundShowDialogPacket.class::isInstance)
                .map(ClientboundShowDialogPacket.class::cast).toList().getLast();
        var buffer=Unpooled.buffer();
        try {
            ClientboundShowDialogPacket.CONTEXT_FREE_STREAM_CODEC.encode(buffer,packet);
            var result=(MultiActionDialog)ClientboundShowDialogPacket.CONTEXT_FREE_STREAM_CODEC.decode(buffer).dialog().value();
            require(result.actions().stream().allMatch(b->!b.button().label().getString().isBlank()),"no blank buttons in any native dialog");
            require(result.common().body().stream().filter(ItemBody.class::isInstance).map(ItemBody.class::cast)
                    .allMatch(b->me.skywars2.game.gui.NewDropRoulette.MODEL.equals(b.item().get(DataComponents.ITEM_MODEL))),"only roulette canvas, no unwanted header item in selection dialogs");
            require(result.common().body().stream().filter(PlainMessage.class::isInstance).map(PlainMessage.class::cast)
                    .noneMatch(b->b.contents().getContents() instanceof TranslatableContents text&&text.getKey().equals("skywars2.upgrader.hidden_stats")),"removed unwanted hidden-stats/shape paragraph");
            return result;
        } finally {buffer.release();}
    }
    private static void dialogClick(WoolBucketChecks.Fixture f,String verb,int index) {
        var id=dialog(f).actions().stream().flatMap(b->b.action().stream()).filter(StaticAction.class::isInstance)
                .map(StaticAction.class::cast).map(a->((ClickEvent.Custom)a.value()).id())
                .filter(key->key.getPath().endsWith("/"+verb+"/"+index)).findFirst().orElseThrow();
        f.client.listener.handleCustomClickAction(new ServerboundCustomClickActionPacket(id,Optional.empty()));
    }
    private static void gates(WoolBucketChecks.Fixture f) {
        var game=f.game;var p=game.players().get(f.owner.getUUID());
        String snow="lbc:true_advancements/event/new_year/snowball_cannon";
        game.config().ranked=false;game.config().vanillaKits=true;
        p.legacyUnlocks.clear();p.lbcUnlocks.clear();p.revokedLegacyUnlocks.clear();p.kit=0;p.lbcKit=0;
        f.owner.entityTags().removeIf(t->t.startsWith("swrg.kit")||t.startsWith("swrg.skill"));
        progress(f,snow,false);progress(f,"lbc:true_advancements/accesories/devilstomach",false);
        game.menus().openDebug(f.owner);
        require(game.debugPerks(f.owner),"explicit gallery context still works");
        game.menus().open(f.owner);
        require(!game.debugPerks(f.owner)&&!game.menus().debugAccess(f.owner),"ordinary root clears stale gallery bypass");
        game.menus().openDebug(f.owner);
        var chest=BlockPos.containing(f.owner.position()).below();f.set(chest,Blocks.ENDER_CHEST.defaultBlockState());
        game.menus().openFromChest(f.owner,chest,false);
        require(!game.debugPerks(f.owner)&&!game.menus().debugAccess(f.owner),"actual ordinary lobby chest clears stale debug bypass");
        for(int source=0;source<25;source++)if(source!=18)require(!OriginalGuiDesign.unlocked(f.owner,"swrg",3000,source,p,game.config()),"unearned ordinary kit remains locked: "+source);
        open(f,GameMenus.Page.LBC_KITS);
        require(!game.lbc().select(f.owner,LbcLoadouts.Kind.KITS,9000,0)&&p.lbcKit==0,"unearned LBC kit cannot be selected");
        open(f,GameMenus.Page.VANILLA_KITS);
        require(gui(f).getGuiElement(25)!=null&&gui(f).getGuiElement(26)!=null&&gui(f).getGuiElement(24)==null,"reset moved left, next bottom-right and Snowman moved off first page");
        click(f,26,ClickType.MOUSE_LEFT);
        var locked=gui(f).getGuiElement(0).getItemStack();
        require(Identifier.parse("lbc:locked").equals(locked.get(DataComponents.ITEM_MODEL)),"second-page Snowman uses shared achievement source lock");
        click(f,0,ClickType.MOUSE_LEFT);require(p.kit==0,"unranked unearned Snowman selection rejected");
        p.kit=25;f.owner.getInventory().clearContent();game.events().giveKit(f.owner);
        require(f.owner.getInventory().countItem(LbcChristmasSnowman.EGG)==0,"stale unauthorized selection never grants a kit");
        p.kit=0;game.config().ranked=true;open(f,GameMenus.Page.VANILLA_KITS_NEXT);click(f,0,ClickType.MOUSE_LEFT);
        require(p.kit==25,"ranked intentionally retains source perk bypass");
        click(f,25,ClickType.MOUSE_LEFT);require(p.kit==0,"new reset slot clears selected kit");
        game.config().ranked=false;progress(f,snow,true);open(f,GameMenus.Page.VANILLA_KITS_NEXT);click(f,0,ClickType.MOUSE_LEFT);
        require(p.kit==25,"actual achievement permits the same native selection");
        f.owner.getInventory().clearContent();game.events().giveKit(f.owner);
        require(f.owner.getInventory().countItem(LbcChristmasSnowman.EGG)==8&&f.owner.getInventory().countItem(Items.SNOWBALL)==64,"earned Snowman still grants authored8 eggs64 snowballs");
        progress(f,snow,false);p.kit=0;f.owner.getInventory().clearContent();
    }
    private static void cosmetics(WoolBucketChecks.Fixture f) {
        var game=f.game;var p=game.players().get(f.owner.getUUID());
        String gate="lbc:true_advancements/event/new_year/father_frost_staff";
        p.winEffect=0;p.legacyUnlocks.remove(gate);p.lbcUnlocks.remove(gate);progress(f,gate,false);
        open(f,GameMenus.Page.COSMETIC_WINS);var item=gui(f).getGuiElement(2).getItemStack();
        require(item.getHoverName().getString().equals(Component.translatable("gui.locked").getString()),"new locked victory reuses old shared locked name");
        var lore=item.get(DataComponents.LORE);
        require(lore!=null&&lore.lines().size()==2&&lore.lines().getLast().getString().equals(
                Component.translatable("lbc.adv.event.new_year.father_frost_staff").getString()),"new locked victory has old-style actual achievement lore");
        int before=f.client.packets().size();click(f,2,ClickType.MOUSE_RIGHT);
        require(p.winEffect==0,"right click explains without equipping locked cosmetic");
        var description=advancement(f,gate).value().display().orElseThrow().description().getString();
        require(f.client.packets().subList(before,f.client.packets().size()).stream().filter(ClientboundSystemChatPacket.class::isInstance)
                .map(ClientboundSystemChatPacket.class::cast).anyMatch(packet->packet.content().getString().equals(description)),"real native RMB handler publishes actual acquisition description");
        progress(f,gate,true);open(f,GameMenus.Page.COSMETIC_WINS);click(f,2,ClickType.MOUSE_LEFT);
        require(p.winEffect==3,"earned new victory effect still selectable");
        p.winEffect=0;progress(f,gate,false);
    }
    private static void donkeyKit(WoolBucketChecks.Fixture f) throws Exception {
        var game=f.game;var p=game.players().get(f.owner.getUUID());
        String gate="lbc:true_advancements/event/new_year/santa_contract";
        game.config().ranked=false;game.config().vanillaKits=true;game.config().lbcSkills=false;
        p.kit=0;p.lbcSkill=0;p.lbcUnlocks.remove(gate);progress(f,gate,false);
        open(f,GameMenus.Page.VANILLA_KITS_NEXT);
        require(gui(f).getGuiElement(1)!=null,"donkey is second ordinary kit on holiday page");
        click(f,1,ClickType.MOUSE_LEFT);require(p.kit==0,"donkey kit respects missing Santa-contract advancement");
        progress(f,gate,true);open(f,GameMenus.Page.VANILLA_KITS_NEXT);click(f,1,ClickType.MOUSE_LEFT);
        require(p.kit==26&&p.lbcSkill==0,"earned donkey selects an ordinary kit, not a skill");
        f.owner.getInventory().clearContent();game.events().giveKit(f.owner);
        require(f.owner.getInventory().countItem(me.skywars2.game.entities.mobs.summons.LbcChristmasDonkey.EGG)==1,"ordinary spawn grants one donkey egg with skills disabled");
        f.owner.getInventory().clearContent();game.config().vanillaKits=false;game.events().giveKit(f.owner);
        require(f.owner.getInventory().countItem(me.skywars2.game.entities.mobs.summons.LbcChristmasDonkey.EGG)==0,"vanilla kit toggle controls donkey grant");
        game.config().vanillaKits=true;open(f,GameMenus.Page.LBC_SKILLS);click(f,26,ClickType.MOUSE_LEFT);
        require(gui(f).getGuiElement(9)==null,"donkey no longer appears as an LBC skill");
        var legacy=new me.skywars2.game.gui.builds.GameBuilds.Build("legacy",0,0,0,37,0,0,new int[0],new int[0],0,0,0,0,0);
        var apply=me.skywars2.game.gui.builds.GameBuilds.class.getDeclaredMethod("apply",net.minecraft.server.level.ServerPlayer.class,me.skywars2.game.gui.builds.GameBuilds.Build.class);
        apply.setAccessible(true);apply.invoke(game.menus().builds(),f.owner,legacy);
        require(p.kit==26&&p.lbcSkill==0,"real saved-build application migrates former skill to kit");
        progress(f,gate,false);apply.invoke(game.menus().builds(),f.owner,legacy);
        require(p.kit==0&&p.lbcSkill==0,"legacy build never grants access without actual ownership");
        var directory=java.nio.file.Files.createTempDirectory("luckywars-donkey-profile-");var file=directory.resolve("players.json");
        try {
            var store=new me.skywars2.game.players.PlayerStore(file,Runnable::run);
            var empty=store.get(java.util.UUID.randomUUID());empty.lbcSkill=37;
            var selected=store.get(java.util.UUID.randomUUID());selected.kit=25;selected.lbcSkill=37;
            store.saveAtomic();var records=com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file)).getAsJsonObject();
            var values=records.entrySet().stream().map(e->e.getValue().getAsJsonObject()).toList();
            require(values.stream().anyMatch(v->v.get("kit").getAsInt()==26&&v.get("lbcSkill").getAsInt()==0),"actual profile serialization migrates an otherwise empty kit choice");
            require(values.stream().anyMatch(v->v.get("kit").getAsInt()==25&&v.get("lbcSkill").getAsInt()==0),"profile migration preserves another selected kit");
            require(values.stream().allMatch(v->v.getAsJsonArray("lbcUnlocks").isEmpty()),"migration grants no achievements or unlocks");
        } finally {java.nio.file.Files.deleteIfExists(file);java.nio.file.Files.deleteIfExists(directory);}
        p.kit=0;f.owner.getInventory().clearContent();
    }
    private static void iconsAndDialogs(WoolBucketChecks.Fixture f) {
        var game=f.game;var p=game.players().get(f.owner.getUUID());
        game.config().eventNewYear=true;p.newYearDrops="[]";p.newYearUpgradePending="";p.casePending="";
        open(f,GameMenus.Page.CASES);
        require(gui(f).getGuiElement(4).getItemStack().is(Items.CHEST),"Santa menu item is a chest");
        var icon=gui(f).getGuiElement(5).getItemStack();
        require(!icon.getHoverName().getStyle().isItalic(),"New Drop name is non-italic");
        var hint=icon.get(DataComponents.LORE).lines().getFirst();
        require(!hint.getStyle().isItalic()&&hint.getStyle().getColor().equals(net.minecraft.network.chat.TextColor.fromLegacyFormat(ChatFormatting.RED)),"empty-input hint red and non-italic");
        click(f,5,ClickType.MOUSE_LEFT);var empty=dialog(f);
        require(empty.actions().size()==1,"empty upgrader has only Close, no empty/reserved input buttons");
        dialogClick(f,"close",0);
        var drop=NewYearDrops.Drop.artifact(Santofact.generate(new Random(5),1,t->SantofactIcons.supported(f.owner,t)));
        NewYearDrops.grant(p,drop);open(f,GameMenus.Page.CASES);
        var ownedLore=gui(f).getGuiElement(5).getItemStack().get(DataComponents.LORE);
        require(ownedLore==null||ownedLore.lines().isEmpty(),"empty hint removed when an owned input exists");
        click(f,5,ClickType.MOUSE_LEFT);var main=dialog(f);
        require(main.columns()==2,"compact input-left and output-right overview");
        var help=(PlainMessage)main.common().body().getFirst();
        require(help.contents().getStyle().getColor().equals(net.minecraft.network.chat.TextColor.fromLegacyFormat(ChatFormatting.AQUA))&&!help.contents().getStyle().isItalic(),"requested help paragraph aqua and non-italic");
        dialogClick(f,"inputs",0);dialogClick(f,"pick",0);dialogClick(f,"targets",0);
        require(dialog(f).actions().size()==6,"target selector offers only four real modes, overview and Close");
        dialogClick(f,"target",0);require(dialog(f).actions().size()==4,"ready overview has two selectors, Upgrade and Close");
        dialogClick(f,"close",0);
        for(int season=0;season<3;season++) {
            game.config().eventNewYear=season==2;game.config().eventHalloween=season==1;
            open(f,GameMenus.Page.KEY_SHOP);
            var models=List.of("case_key_kit","case_key_sound","case_key_cage","case_key_rare",
                    season==2?"case_key_santa":season==1?"case_key_halloween":"case_key_pandora");
            for(int slot=0;slot<15;slot++)require(Identifier.parse("lbc:"+models.get(slot/3)).equals(
                    gui(f).getGuiElement(slot).getItemStack().get(DataComponents.ITEM_MODEL)),"all shop key tiers use separate native generated models: "+slot);
        }
        f.owner.closeContainer();
    }
    public static void run(GameController game) {
        try(var f=new WoolBucketChecks.Fixture(game,false)) {
            var profile=new MatchValueSnapshot(game.players().get(f.owner.getUUID()));
            var stage=GameController.class.getDeclaredField("stage");stage.setAccessible(true);
            var ready=GameController.class.getDeclaredField("lobbyReady");ready.setAccessible(true);
            var previous=game.stage();boolean previousReady=ready.getBoolean(game);
            try {
                f.prepareParticipants();stage.set(game,GameController.Stage.LOBBY);ready.setBoolean(game,true);
                gates(f);donkeyKit(f);cosmetics(f);iconsAndDialogs(f);
            } finally {
                f.owner.closeContainer();game.menus().newDrop().left(f.owner);profile.restore();
                stage.set(game,previous);ready.setBoolean(game,previousReady);
            }
        } catch(Exception failure){throw new IllegalStateException("Lobby menu native fixture",failure);}
        SkyWars2.LOGGER.info("[check] PASS lobby-menu-corrections (actual ordinary/debug chest boundaries, unranked/earned/ranked kit gates, paged Snowman/reset/native grant, shared locked victory lore/RMB, Santa chest, empty-state styling, compact native dialog codec/auth and seven shop key models)");
    }
}
