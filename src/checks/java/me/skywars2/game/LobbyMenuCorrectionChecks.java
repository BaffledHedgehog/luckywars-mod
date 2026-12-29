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
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.DialogListDialog;
import net.minecraft.server.dialog.Dialogs;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.SimpleDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.tags.DialogTags;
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
    private static Dialog dialog(WoolBucketChecks.Fixture f) {
        var packet=f.client.packets().stream().filter(ClientboundShowDialogPacket.class::isInstance)
                .map(ClientboundShowDialogPacket.class::cast).toList().getLast();
        var buffer=Unpooled.buffer();
        try {
            ClientboundShowDialogPacket.CONTEXT_FREE_STREAM_CODEC.encode(buffer,packet);
            var result=ClientboundShowDialogPacket.CONTEXT_FREE_STREAM_CODEC.decode(buffer).dialog().value();
            require(((SimpleDialog)result).mainActions().stream().allMatch(b->!b.button().label().getString().isBlank()),"no blank buttons in any native dialog");
            require(result.common().body().stream().noneMatch(ItemBody.class::isInstance),"no leftover item model or header above the glyph canvas");
            require(result.common().body().stream().filter(PlainMessage.class::isInstance).map(PlainMessage.class::cast)
                    .noneMatch(b->b.contents().getContents() instanceof TranslatableContents text&&text.getKey().equals("skywars2.upgrader.hidden_stats")),"removed unwanted hidden-stats/shape paragraph");
            return result;
        } finally {buffer.release();}
    }
    private static void dialogClick(WoolBucketChecks.Fixture f,String verb,int index) {
        var id=NewDropGuiChecks.actions(dialog(f))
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
        var lockedLbcLore=gui(f).getGuiElement(0).getItemStack().get(DataComponents.LORE).lines();
        require(lockedLbcLore.get(lockedLbcLore.size()-2).getContents() instanceof TranslatableContents pick&&pick.getKey().equals("pick_rate")
                &&lockedLbcLore.getLast().getContents() instanceof TranslatableContents win&&win.getKey().equals("win_rate"),"locked LBC items retain both real source statistic rows");
        require(!game.lbc().select(f.owner,LbcLoadouts.Kind.KITS,9000,0)&&p.lbcKit==0,"unearned LBC kit cannot be selected");
        open(f,GameMenus.Page.VANILLA_KITS);
        var lockedSwrgLore=gui(f).getGuiElement(0).getItemStack().get(DataComponents.LORE).lines();
        require(lockedSwrgLore.get(lockedSwrgLore.size()-2).getContents() instanceof TranslatableContents pick&&pick.getKey().equals("pick_rate")
                &&lockedSwrgLore.getLast().getContents() instanceof TranslatableContents win&&win.getKey().equals("win_rate"),"ordinary locked case items retain both statistic rows");
        require(gui(f).getGuiElement(25)!=null&&gui(f).getGuiElement(26)!=null&&gui(f).getGuiElement(24)!=null,"first-page slot24 occupied, reset25 and next26");
        click(f,26,ClickType.MOUSE_LEFT);
        require(gui(f).getGuiElement(0)!=null&&gui(f).getGuiElement(1)==null&&gui(f).getGuiElement(26)==null,"donkey at second-page slot0, no bottom-right arrow without page3");
        click(f,18,ClickType.MOUSE_LEFT);
        require(gui(f).getGuiElement(24)!=null&&gui(f).getTitle().getString().equals(Component.translatable("skywars2.gui.title.vanilla_kits").getString()),"second-page left Back returns to first kit page, not hub");
        var locked=gui(f).getGuiElement(24).getItemStack();
        require(Identifier.parse("lbc:locked").equals(locked.get(DataComponents.ITEM_MODEL)),"first-page Snowman retains shared achievement source lock");
        click(f,24,ClickType.MOUSE_LEFT);require(p.kit==0,"unranked unearned Snowman selection rejected");
        p.kit=25;f.owner.getInventory().clearContent();game.events().giveKit(f.owner);
        require(f.owner.getInventory().countItem(LbcChristmasSnowman.EGG)==0,"stale unauthorized selection never grants a kit");
        p.kit=0;game.config().ranked=true;open(f,GameMenus.Page.VANILLA_KITS);click(f,24,ClickType.MOUSE_LEFT);
        require(p.kit==25,"ranked intentionally retains source perk bypass");
        click(f,25,ClickType.MOUSE_LEFT);require(p.kit==0,"new reset slot clears selected kit");
        game.config().ranked=false;progress(f,snow,true);open(f,GameMenus.Page.VANILLA_KITS);click(f,24,ClickType.MOUSE_LEFT);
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
        progress(f,gate,true);open(f,GameMenus.Page.COSMETIC_WINS);
        require(gui(f).getGuiElement(2).getItemStack().is(Items.ICE),"North Pole uses regular ice");
        click(f,2,ClickType.MOUSE_LEFT);
        require(p.winEffect==3,"earned new victory effect still selectable");
        p.winEffect=0;progress(f,gate,false);
    }
    private static void donkeyKit(WoolBucketChecks.Fixture f) throws Exception {
        var game=f.game;var p=game.players().get(f.owner.getUUID());
        String gate="lbc:true_advancements/event/new_year/santa_contract";
        game.config().ranked=false;game.config().vanillaKits=true;game.config().lbcSkills=false;
        p.kit=0;p.lbcSkill=0;p.lbcUnlocks.remove(gate);progress(f,gate,false);
        open(f,GameMenus.Page.VANILLA_KITS_NEXT);
        require(gui(f).getGuiElement(0)!=null,"donkey is at second-page slot0");
        click(f,0,ClickType.MOUSE_LEFT);require(p.kit==0,"donkey kit respects missing Santa-contract advancement");
        progress(f,gate,true);open(f,GameMenus.Page.VANILLA_KITS_NEXT);click(f,0,ClickType.MOUSE_LEFT);
        require(p.kit==26&&p.lbcSkill==0,"earned donkey selects an ordinary kit, not a skill");
        require(game.lbc().statisticsChoices(f.owner).get("swrg_kit").equals(List.of(26)),"new holiday kit participates in the same native statistics family");
        f.owner.getInventory().clearContent();game.events().giveKit(f.owner);
        require(f.owner.getInventory().countItem(me.skywars2.game.entities.mobs.summons.LbcChristmasDonkey.EGG)==1,"ordinary spawn grants one donkey egg with skills disabled");
        f.owner.getInventory().clearContent();game.config().vanillaKits=false;game.events().giveKit(f.owner);
        require(f.owner.getInventory().countItem(me.skywars2.game.entities.mobs.summons.LbcChristmasDonkey.EGG)==0,"vanilla kit toggle controls donkey grant");
        game.config().vanillaKits=true;game.config().ranked=true;
        open(f,GameMenus.Page.LBC_SKILLS);click(f,26,ClickType.MOUSE_LEFT);
        require(gui(f).getGuiElement(9).getItemStack().is(Items.BLUE_ICE),"Zero Field occupies the former donkey skill slot");
        game.config().ranked=false;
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
    private static boolean quietSince(WoolBucketChecks.Fixture f,int before) {
        // SGui must acknowledge predicted cursor/slot changes even for an inert
        // button. Only inventory synchronization is allowed, never dialogs/sound/chat.
        var acknowledgements=java.util.Set.of("ClientboundContainerSetContentPacket","ClientboundContainerSetSlotPacket",
                "ClientboundContainerSetDataPacket","ClientboundSetCursorItemPacket","ClientboundSetPlayerInventoryPacket");
        return f.client.packets().subList(before,f.client.packets().size()).stream()
                .allMatch(packet->acknowledgements.contains(packet.getClass().getSimpleName()));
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
        var emptyGui=gui(f);String beforeInventory=p.newYearDrops,beforePending=p.newYearUpgradePending;
        int beforeEmptyClick=f.client.packets().size();
        for(var type:List.of(ClickType.MOUSE_LEFT,ClickType.MOUSE_RIGHT,ClickType.MOUSE_LEFT_SHIFT,ClickType.MOUSE_RIGHT_SHIFT))click(f,5,type);
        require(gui(f)==emptyGui&&quietSince(f,beforeEmptyClick)&&p.newYearDrops.equals(beforeInventory)
                &&p.newYearUpgradePending.equals(beforePending),"empty NewDrop button is entirely inert: no dialog, sound, message or journal mutation");
        var reserved=new NewYearDrops.Drop(java.util.UUID.randomUUID().toString(),"reserved_01","{\"opaque\":123}");
        NewYearDrops.grant(p,reserved);open(f,GameMenus.Page.CASES);int beforeReserved=f.client.packets().size();click(f,5,ClickType.MOUSE_LEFT);
        require(quietSince(f,beforeReserved),"unsupported reserved drops do not make NewDrop clickable");
        NewYearDrops.replace(p,reserved.id(),null);
        var drop=NewYearDrops.Drop.artifact(Santofact.generate(new Random(5),1,t->SantofactIcons.supported(f.owner,t)));
        NewYearDrops.grant(p,drop);open(f,GameMenus.Page.CASES);
        NewYearDrops.replace(p,drop.id(),null);int beforeStale=f.client.packets().size();click(f,5,ClickType.MOUSE_LEFT);
        require(quietSince(f,beforeStale),"stale enabled entry rechecks current inventory before sound or navigation");
        NewYearDrops.grant(p,drop);open(f,GameMenus.Page.CASES);
        var ownedLore=gui(f).getGuiElement(5).getItemStack().get(DataComponents.LORE);
        require(ownedLore==null||ownedLore.lines().isEmpty(),"empty hint removed when an owned input exists");
        click(f,5,ClickType.MOUSE_LEFT);var main=dialog(f);
        require(main instanceof net.minecraft.server.dialog.NoticeDialog,"single icon canvas has pinned Close footer");
        var help=(PlainMessage)main.common().body().get(1);
        require(help.contents().getStyle().getColor().equals(net.minecraft.network.chat.TextColor.fromLegacyFormat(ChatFormatting.AQUA))&&!help.contents().getStyle().isItalic(),"requested help paragraph aqua and non-italic");
        dialogClick(f,"pick",0);
        require(((SimpleDialog)dialog(f)).mainActions().size()==1&&NewDropGuiChecks.actions(dialog(f)).filter(id->id.getPath().contains("/target/")).count()==9,"full 3x3 grid and only Close footer before choosing mode");
        dialogClick(f,"target",0);require(((SimpleDialog)dialog(f)).mainActions().size()==2,"ready canvas has only Upgrade and Close footer");
        dialogClick(f,"close",0);
        for(int season=0;season<3;season++) {
            game.config().eventNewYear=season==2;game.config().eventHalloween=season==1;
            open(f,GameMenus.Page.KEY_SHOP);
            var models=List.of("classic","kits","skills","cosmetics",
                    season==2?"north":season==1?"halloween_key":"unknown_key");
            for(int slot=0;slot<15;slot++) {
                String suffix="_x"+new int[]{1,5,10}[slot%3];
                require(Identifier.parse("lbc:"+models.get(slot/3)+suffix).equals(
                        gui(f).getGuiElement(slot).getItemStack().get(DataComponents.ITEM_MODEL)),
                        "all shop quantities use correctly named key models: "+slot);
            }
            if(season==2)for(int slot=12;slot<=14;slot++) {
                var name=gui(f).getGuiElement(slot).getItemStack().getHoverName();
                require(net.minecraft.network.chat.TextColor.fromLegacyFormat(ChatFormatting.AQUA).equals(name.getStyle().getColor())
                        &&!name.getStyle().isItalic(),"all three North key names are aqua and non-italic");
            }
            for(int tier=0;tier<3;tier++) {
                var usual=gui(f).getGuiElement(tier).getItemStack().get(DataComponents.LORE).lines().getFirst();
                var seasonal=gui(f).getGuiElement(12+tier).getItemStack().get(DataComponents.LORE).lines();
                require(seasonal.size()==4&&seasonal.getFirst().getString().equals(usual.getString()),"North/Pandora/Jack all show the authored1/5/10 count, preserving hint, price and balance");
                int amount=new int[]{1,5,10}[tier],price=new int[]{100,400,750}[tier];
                int keys=p.keys[4],coins=p.coins;p.memcoins=10000;
                click(f,12+tier,ClickType.MOUSE_LEFT);
                require(p.keys[4]==keys+amount&&p.memcoins==10000-price&&p.coins==coins,"displayed seasonal quantity matches actual purchase without price changes");
            }
        }
        f.owner.closeContainer();
    }
    static void pauseMenu(GameController game) {
        var dialogs=game.server().registryAccess().lookupOrThrow(Registries.DIALOG);
        var entries=dialogs.getOrThrow(DialogTags.PAUSE_SCREEN_ADDITIONS);
        // Vanilla uses CUSTOM_OPTIONS for multiple pause entries and labels each by its external title.
        var options=(DialogListDialog)dialogs.getOrThrow(Dialogs.CUSTOM_OPTIONS).value();
        require(entries.size()==2&&options.dialogs().size()==2,"two entries in vanilla pause submenu");
        var red=net.minecraft.network.chat.TextColor.fromLegacyFormat(ChatFormatting.RED);
        for(int i=0;i<2;i++) {
            var menu=entries.get(i).value();
            require(menu==options.dialogs().get(i).value()
                    &&menu==dialogs.getValue(Identifier.parse(i==0?"skywars2:community":"skywars2:downloads")),
                    "community and downloads in pause order");
            var title=menu.common().computeExternalTitle();
            require(red.equals(title.getStyle().getColor())&&title.getContents() instanceof TranslatableContents text
                    &&text.getKey().equals(i==0?"skywars2.menu.community.join":"skywars2.menu.community.addons"),
                    "red pause submenu title "+i);
        }
        var community=(MultiActionDialog)entries.get(0).value();
        var menu=(MultiActionDialog)entries.get(1).value();
        require(community.actions().size()==1&&community.exitAction().isPresent()
                &&menu.actions().size()==3&&menu.exitAction().isPresent(),"Discord and separate downloads each have Back");
        var labels=List.of("skywars2.menu.community.open","skywars2.menu.community.media_client",
                "skywars2.menu.community.uncensored","skywars2.menu.community.high_res");
        for(int i=0;i<labels.size();i++) {
            var button=i==0?community.actions().getFirst():menu.actions().get(i-1);
            var label=button.button().label();
            var text=(TranslatableContents)label.getContents();
            require(labels.get(i).equals(text.getKey())&&!label.getString().isBlank(),"translated download button "+i);
            require(label.getStyle().getColor()==null,"normal text for links");
            var action=(StaticAction)button.action().orElseThrow();
            var url=((ClickEvent.OpenUrl)action.value()).uri();
            require(url.getHost()!=null&&url.getUserInfo()==null&&List.of("http","https").contains(url.getScheme()),
                    "browser URL for "+text.getKey());
            switch(i) {
                case 0 -> require(url.toString().equals("https://discord.gg/b-gensokyo"),"Discord invite");
                case 1 -> require(text.getArgs().length==1&&url.getPath().endsWith("/skywars2-media-client-"+text.getArgs()[0]+".jar"),
                        "media client version matches the download");
                case 2,3 -> require(url.getPath().endsWith(i==2?"_override_uncensored.zip":"_override_high_res.zip"),
                        "correct resource pack for "+text.getKey());
            }
        }
    }

    public static void run(GameController game) {
        try(var f=new WoolBucketChecks.Fixture(game,false)) {
            pauseMenu(game);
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
        SkyWars2.LOGGER.info("[check] PASS lobby-menu-corrections (actual ordinary/debug chest boundaries, unranked/earned/ranked kit gates, paged Snowman24/Donkey0, single Back arrow/last-page empty slot/reset/native grant, shared locked victory lore/RMB, Santa chest, inert empty/stale entry, seasonal quantities/purchases, compact native dialog codec/auth and seven shop key models)");
    }
}
