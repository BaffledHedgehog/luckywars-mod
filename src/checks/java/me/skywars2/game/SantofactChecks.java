package me.skywars2.game;

import com.google.gson.Gson;
import eu.pb4.sgui.api.ClickType;
import eu.pb4.sgui.api.SguiUtils;
import eu.pb4.sgui.api.gui.SimpleGui;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import me.skywars2.SkyWars2;
import me.skywars2.game.gui.GameMenus;
import me.skywars2.game.gui.LbcCases;
import me.skywars2.game.gui.NewDropCanvas;
import me.skywars2.game.gui.NewDropUpgrader;
import me.skywars2.game.gui.NewDropRoulette;
import me.skywars2.game.gui.SantofactIcons;
import me.skywars2.game.gui.loadouts.LbcLoadouts;
import me.skywars2.game.match.checkpoints.MatchValueSnapshot;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.players.PlayerStore;
import me.skywars2.game.skills.levelups.Santofact;
import me.skywars2.game.skills.levelups.SantofactMath;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.NoticeDialog;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ContainerInput;

/** Real native loadout, SGui, authenticated dialog packets, journals and disk failures. */
public final class SantofactChecks {
    private static final Gson JSON=new Gson();
    private SantofactChecks() {}
    private static void require(boolean value,String reason) {
        if(!value)throw new IllegalStateException("Santofacts: "+reason);
    }
    private static Santofact.Trait trait(String key) {
        return Santofact.traits().stream().filter(t->t.key().equals(key)).findFirst().orElseThrow();
    }
    private static NewYearDrops.Drop baseline() {
        return NewYearDrops.Drop.artifact(new Santofact(UUID.randomUUID().toString(),1,"cube",0x36d5f3,
                List.of(new Santofact.Effect(trait("attack_damage"),1,1),
                        new Santofact.Effect(trait("mana_regeneration"),1,1),
                        new Santofact.Effect(trait("armor"),1,-1)),1));
    }
    private static Dialog nativeDialog(WoolBucketChecks.Fixture f) {
        var packet=f.client.packets().stream().filter(ClientboundShowDialogPacket.class::isInstance)
                .map(ClientboundShowDialogPacket.class::cast).toList().getLast();
        var buffer=Unpooled.buffer();
        try {
            ClientboundShowDialogPacket.CONTEXT_FREE_STREAM_CODEC.encode(buffer,packet);
            return ClientboundShowDialogPacket.CONTEXT_FREE_STREAM_CODEC.decode(buffer).dialog().value();
        } finally {buffer.release();}
    }
    private static Dialog dialog(WoolBucketChecks.Fixture f) {return nativeDialog(f);}
    private static NewDropRoulette.Frame wheel(Dialog dialog) {
        return NewDropGuiChecks.wheel(dialog);
    }
    private static Identifier action(Dialog dialog,String verb,int index) {
        return NewDropGuiChecks.actions(dialog).filter(id->id.getPath().endsWith("/"+verb+"/"+index))
                .findFirst().orElseThrow();
    }

    private static void click(WoolBucketChecks.Fixture f,Identifier id) {
        f.client.listener.handleCustomClickAction(new ServerboundCustomClickActionPacket(id,Optional.empty()));
    }
    private static SimpleGui menu(WoolBucketChecks.Fixture f,GameMenus.Page page) {
        f.game.menus().open(f.owner,page);
        require(SguiUtils.getCurrentGui(f.owner) instanceof SimpleGui,"real SGui opened");
        return (SimpleGui)SguiUtils.getCurrentGui(f.owner);
    }
    private static void storage(PlayerStore.Profile p) {
        p.newYearDrops="[]";
        var a=baseline();NewYearDrops.grant(p,a);
        var future=new NewYearDrops.Drop(UUID.randomUUID().toString(),"reserved_01","{\"opaque\":123}");
        NewYearDrops.grant(p,future);
        String encoded=p.newYearDrops;
        var checkpoint=new MatchValueSnapshot(p);p.santofactSlots[0]=a.id();
        NewYearDrops.replace(p,a.id(),null);p.newYearUpgradePending="changed";
        checkpoint.restore();
        require(p.newYearDrops.equals(encoded)&&p.santofactSlots[0]==null&&p.newYearUpgradePending.isEmpty(),
                "typed rollback independently restores inventory, shared slots and accepted attempt");
        require(NewYearDrops.read(p).equals(List.of(a,future)),"typed inventory roundtrip preserves unknown future kinds");
        boolean rejected=false;try{NewYearDrops.grant(p,a);}catch(IllegalStateException|IllegalArgumentException expected){rejected=true;}
        require(rejected&&p.newYearDrops.equals(encoded),"duplicate identity never duplicates or compensates");
        p.newYearDrops="broken";rejected=false;
        try{NewYearDrops.read(p);}catch(RuntimeException expected){rejected=true;}
        require(rejected&&p.newYearDrops.equals("broken"),"malformed data retained for repair, no reroll/reset");
        p.newYearDrops=encoded;
    }
    private static NewYearDrops.Drop sample(Santofact.Trait a,Santofact.Trait b,Santofact.Trait penalty) {
        return NewYearDrops.Drop.artifact(new Santofact(UUID.randomUUID().toString(),1,"cube",0x36d5f3,
                List.of(new Santofact.Effect(a,1,1),new Santofact.Effect(b,1,1),
                        new Santofact.Effect(penalty,1,-1)),1));
    }
    private static void crystalLayers(WoolBucketChecks.Fixture f) {
        for(double q:new double[]{1,500,500.01,1000}) {
            var artifact=Santofact.generate(new Random(820),q,t->SantofactIcons.supported(f.owner,t));
            var drop=NewYearDrops.Drop.artifact(artifact);
            var data=SantofactIcons.artifact(drop).get(DataComponents.CUSTOM_MODEL_DATA);
            var icon=NewDropCanvas.artifact(f.owner,drop,1,false,null,false);
            int form=Santofact.FORMS.indexOf(artifact.form());
            require(icon.getString().indexOf(0xe100+form)>=0 && data.colors().getFirst()==artifact.displayColor(),
                    "crystal primary layer at "+q);
            require((icon.getString().indexOf(0xe104+form)>=0)==(q>500)
                    && data.flags().equals(q>500?List.of(true):List.of())
                    && data.colors().size()==(q>500?2:1)
                    && (q<=500 || data.colors().getLast()==artifact.brightColor()),"crystal overlay at "+q);
        }
    }
    private static void resistanceLore() {
        var ordinary=trait("knockback_resistance");
        var blast=trait("explosion_knockback_resistance");
        var percent=new Santofact.Trait(ordinary.key(),ordinary.attribute(),"","add_multiplied_total",.1,.65);
        for(var drop:List.of(sample(ordinary,blast,trait("attack_knockback")),
                sample(ordinary,trait("armor"),blast),sample(percent,blast,trait("luck")))){
            var artifact=drop.artifact();
            var lore=SantofactIcons.artifact(drop).get(DataComponents.LORE).lines();
            for(int i=0;i<3;i++){
                var effect=artifact.effects().get(i);
                double raw=artifact.amount(effect);
                double scale=percent.equals(effect.trait())?100:ordinary.equals(effect.trait())||blast.equals(effect.trait())?10:1;
                String expected=(raw>=0?"+":"")+SantofactIcons.number(raw*scale)+(percent.equals(effect.trait())?"%":"");
                var text=(net.minecraft.network.chat.contents.TranslatableContents)lore.get(i).getContents();
                require(expected.equals(text.getArgs()[1]),"resistance display unit for "+effect.trait().key()
                        +": expected "+expected+" but got "+text.getArgs()[1]);
            }
        }
    }
    private static void revisedTraits(WoolBucketChecks.Fixture f) {
        resistanceLore();
        var game=f.game;var p=game.players().get(f.owner.getUUID());var mana=game.items().mana();
        game.config().lbcLevelups=true;game.config().lbcLevelupLimit=2;game.config().ranked=true;
        game.lbc().clear(f.owner);mana.resetResources(f.owner);
        p.newYearDrops="[]";Arrays.fill(p.levelups,0);Arrays.fill(p.santofactSlots,null);
        require(Santofact.traits().stream().noneMatch(t->t.resource().equals("mana")),"initial mana retired");
        var hp=trait("health_regeneration");
        var first=sample(hp,trait("scale"),trait("gravity"));
        var second=sample(trait("maximum_mana"),trait("attack_speed"),trait("safe_fall_distance"));
        var legacy=sample(new Santofact.Trait("mana","","mana","add_value",1500,.75),
                new Santofact.Trait("scale","minecraft:scale","","add_value",.25,.15),hp);
        for(var item:List.of(first,second,legacy))NewYearDrops.grant(p,item);
        var text=SantofactIcons.artifact(first).get(DataComponents.LORE).lines();
        require(text.get(0).getString().contains("+0.01125")&&text.get(1).getString().contains("-6")
                &&text.get(1).getString().contains("%")&&text.get(2).getString().contains("+60"),
                "fractional healing and signed multiplication in tooltips");
        var belt=game.items().regenerationBelt();double rate=belt.rate(f.owner);
        double gravity=f.owner.getAttributeValue(Attributes.GRAVITY),scale=f.owner.getAttributeValue(Attributes.SCALE);
        p.santofactSlots[0]=first.id();p.santofactSlots[1]=second.id();
        for(int i=0;i<2;i++) {
            game.lbc().apply(f.owner,false);
            require(Math.abs(belt.rate(f.owner)-rate-.01125)<1e-8,"fractional HP per tick applied once");
            require(Math.abs(f.owner.getAttributeValue(Attributes.SCALE)-scale*(1-.06))<1e-8
                    &&Math.abs(f.owner.getAttributeValue(Attributes.GRAVITY)-gravity*1.6)<1e-8,
                    "negative size bonus and positive gravity penalty");
            require(mana.maximum(f.owner)==6125&&mana.get(f.owner)==5000,"maximum only");
        }
        p.santofactSlots[1]=null;p.levelups[1]=32;game.lbc().apply(f.owner,false);
        require(mana.maximum(f.owner)==0&&Math.abs(belt.rate(f.owner)-rate-.01125)<1e-8,
                "Nulla leaves health regeneration active");
        game.lbc().clear(f.owner);p.levelups[1]=0;mana.resetResources(f.owner);
        p.santofactSlots[0]=legacy.id();game.lbc().apply(f.owner,false);
        require(mana.get(f.owner)==5867&&Math.abs(belt.rate(f.owner)-rate+.1)<1e-8
                &&Math.abs(f.owner.getAttributeValue(Attributes.SCALE)-scale-.1875)<1e-8,
                "legacy stored bases retained, HP penalty subtracts from bonus");
        game.lbc().clear(f.owner);
        require(mana.get(f.owner)==5000&&Math.abs(belt.rate(f.owner)-rate)<1e-8,"clear restores resource rates");
        var oxygen=trait("oxygen_bonus");
        require(oxygen.operation().equals("add_value")&&oxygen.base()==1,"double average breath from zero oxygen bonus");
        var multiplier=sample(new Santofact.Trait("maximum_mana","","maximum","add_multiplied_total",.2,.8),
                new Santofact.Trait("mana_regeneration","","regeneration","add_multiplied_total",.2,1),oxygen);
        NewYearDrops.grant(p,multiplier);
        p.santofactSlots[0]=multiplier.id();p.santofactSlots[1]=second.id();
        game.lbc().apply(f.owner,false);
        require(mana.maximum(f.owner)==6642&&mana.baseRegen(f.owner)==11,"multiply after flat values");
        require(f.owner.getAttributeValue(Attributes.OXYGEN_BONUS)==-5,"signed oxygen applied at zero base");
        var lines=SantofactIcons.artifact(multiplier).get(DataComponents.LORE).lines();
        require(lines.get(1).getString().contains("+6")&&lines.get(1).getString().contains("%")
                &&lines.get(2).getString().contains("-83.3"),"fractional multipliers and expected underwater time");
        game.lbc().clear(f.owner);
        require(mana.maximum(f.owner)==5000&&mana.baseRegen(f.owner)==10,"reversible multiplied delta");
        var friction=trait("friction_modifier");
        var grip=sample(friction,hp,oxygen);
        var slip=sample(hp,oxygen,friction);
        NewYearDrops.grant(p,grip);NewYearDrops.grant(p,slip);
        Arrays.fill(p.santofactSlots,null);
        double initial=f.owner.getAttributeValue(Attributes.FRICTION_MODIFIER);
        p.santofactSlots[0]=grip.id();game.lbc().apply(f.owner,false);
        require(Math.abs(f.owner.getAttributeValue(Attributes.FRICTION_MODIFIER)-initial-.3515625)<1e-8,"positive friction increases grip");
        p.santofactSlots[0]=slip.id();game.lbc().apply(f.owner,false);
        require(f.owner.getAttribute(Attributes.FRICTION_MODIFIER).getModifiers().stream()
                .anyMatch(m->m.id().toString().startsWith("skywars2:santofact/")&&m.amount()==-2.5),
                "amplified friction penalty before vanilla clamping");
        game.lbc().clear(f.owner);
        require(f.owner.getAttributeValue(Attributes.FRICTION_MODIFIER)==initial,"friction restored on unequip");
    }
    private static void perks(WoolBucketChecks.Fixture f) {
        var game=f.game;var p=game.players().get(f.owner.getUUID());var mana=game.items().mana();
        game.config().lbcLevelups=true;game.config().lbcLevelupLimit=2;game.config().ranked=true;
        game.lbc().clear(f.owner);mana.resetResources(f.owner);
        p.newYearDrops="[]";Arrays.fill(p.levelups,0);Arrays.fill(p.santofactSlots,null);p.lbcLevelupSlot=0;
        var a=baseline();NewYearDrops.grant(p,a);
        require(game.lbc().selectSantofact(f.owner,a.id())&&p.levelups[0]==0&&a.id().equals(p.santofactSlots[0]),"ordinary shared slot selects owned artifact");
        require(!game.lbc().selectSantofact(f.owner,a.id()),"one owned item cannot be equipped twice");
        String statCategory=me.skywars2.game.gui.loadouts.LbcPerkStatistics.santofactCategory(a.id());
        require(game.lbc().statisticsChoices(f.owner).get(statCategory).equals(List.of(1)),"accepted match snapshot includes the owned artifact identity");
        double damage=f.owner.getAttributeValue(Attributes.ATTACK_DAMAGE),armor=f.owner.getAttributeValue(Attributes.ARMOR);
        game.lbc().apply(f.owner,false);
        require(Math.abs(f.owner.getAttributeValue(Attributes.ATTACK_DAMAGE)-damage-.4)<1e-8,"scaled native damage from the original perk basis");
        require(f.owner.getAttribute(Attributes.ARMOR).getModifiers().stream().anyMatch(m->m.id().toString().startsWith("skywars2:santofact/")&&m.amount()==-20),"native amplified armor penalty, even when vanilla clamps its final value");
        require(mana.baseRegen(f.owner)==13,"artifact mana regen shares ordinary resource layer");
        game.lbc().apply(f.owner,false);require(mana.baseRegen(f.owner)==13,"reapplying never stacks artifact resources");
        p.santofactSlots[1]=a.id();game.lbc().apply(f.owner,false);require(mana.baseRegen(f.owner)==13,"malformed duplicate slots do not stack");
        require(game.lbc().statisticsChoices(f.owner).get(statCategory).equals(List.of(1)),"duplicate artifact slots cannot multiply statistics");
        game.lbc().clear(f.owner);p.santofactSlots[1]=null;p.levelups[1]=32;mana.resetResources(f.owner);
        game.lbc().apply(f.owner,false);require(mana.get(f.owner)==0&&mana.maximum(f.owner)==0&&mana.baseRegen(f.owner)==0,"Nulla remains final over artifact resource bonuses");
        game.lbc().clear(f.owner);p.levelups[1]=0;mana.resetResources(f.owner);game.config().lbcLevelups=false;
        game.lbc().apply(f.owner,false);require(mana.baseRegen(f.owner)==10&&Math.abs(f.owner.getAttributeValue(Attributes.ATTACK_DAMAGE)-damage)<1e-8,"disabled ordinary upgrades disable artifacts too");
        require(!game.lbc().statisticsChoices(f.owner).containsKey(statCategory),"disabled artifacts do not count as match choices");
        game.config().lbcLevelups=true;p.lbcLevelupSlot=0;
        require(game.lbc().select(f.owner,LbcLoadouts.Kind.LEVELUPS,8100,1)&&p.santofactSlots[0]==null,"ordinary perk overwrites artifact in the same slot");
        p.lbcLevelupSlot=0;require(game.lbc().selectSantofact(f.owner,a.id())&&p.levelups[0]==0,"artifact overwrites ordinary perk");
        game.config().lbcLevelupLimit=1;Arrays.fill(p.levelups,0);Arrays.fill(p.santofactSlots,null);
        game.lbc().restoreSantofacts(f.owner,new String[]{UUID.randomUUID().toString(),a.id(),a.id()});
        require(a.id().equals(p.santofactSlots[0])&&p.santofactSlots[1]==null&&NewYearDrops.read(p).size()==1,"saved build only restores currently owned IDs within ordinary cap");
        NewYearDrops.replace(p,a.id(),null);game.lbc().clear(f.owner);mana.resetResources(f.owner);
        game.lbc().apply(f.owner,false);
        require(p.santofactSlots[0]==null&&mana.baseRegen(f.owner)==10
                &&Math.abs(f.owner.getAttributeValue(Attributes.ATTACK_DAMAGE)-damage)<1e-8
                &&!game.lbc().statisticsChoices(f.owner).containsKey(statCategory),
                "consumed equipped artifact frees slot and grants no attribute/mana/statistics bonuses at loadout application");
        game.lbc().clear(f.owner);Arrays.fill(p.levelups,0);Arrays.fill(p.santofactSlots,null);game.config().lbcLevelups=false;
    }
    private static void collection(WoolBucketChecks.Fixture f) {
        var p=f.game.players().get(f.owner.getUUID());p.newYearDrops="[]";
        var ordinary=me.skywars2.game.gui.OriginalGuiDesign.button(f.owner,"lbc",8000,0,p,f.game.config());
        var gui=menu(f,GameMenus.Page.LBC_LEVELUPS);gui.click(26,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        for(boolean ranked:new boolean[]{false,true}) {
            f.game.config().ranked=ranked;gui=menu(f,GameMenus.Page.LBC_LEVELUPS);
            var entry=gui.getGuiElement(17).getItemStack();
            require(entry.is(net.minecraft.world.item.Items.REPEATING_COMMAND_BLOCK)
                    &&Identifier.parse(f.game.config().eventNewYear?"lbc:locked_case_new_year":f.game.config().eventHalloween?"lbc:locked_case_halloween":"lbc:locked_case_pandora").equals(entry.get(DataComponents.ITEM_MODEL)),"empty collection uses the seasonal ice case-lock model regardless of ranked");
            var name=entry.getHoverName();
            require(name.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text&&text.getKey().equals("gui.locked1")
                    &&name.getStyle().isBold()&&!name.getStyle().isItalic(),"native ordinary-case modifier supplies locked title and non-italic bold style");
            var source=entry.get(DataComponents.LORE).lines().getFirst();
            require(source.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text&&text.getKey().equals(f.game.config().eventNewYear?"skywars2.new_year.from_santa":f.game.config().eventHalloween?"skywars2.new_year.not_halloween":"skywars2.new_year.not_pandora")
                    &&!source.getStyle().isItalic(),"locked collection identifies Santa as the source");
            gui.click(17,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
            require(SguiUtils.getCurrentGui(f.owner)==gui&&p.newYearDrops.equals("[]"),"locked collection entry does not open an empty page or mutate ownership");
        }
        var low=NewYearDrops.Drop.artifact(Santofact.generate(new Random(190),.5,t->SantofactIcons.supported(f.owner,t)));
        var high=NewYearDrops.Drop.artifact(Santofact.generate(new Random(191),650,t->SantofactIcons.supported(f.owner,t)));
        NewYearDrops.grant(p,low);
        for(int i=0;i<18;i++)NewYearDrops.grant(p,baseline());
        NewYearDrops.grant(p,high);
        var originalOrder=p.newYearDrops;
        gui=menu(f,GameMenus.Page.LBC_LEVELUPS);
        var entry=gui.getGuiElement(17).getItemStack();
        require(Identifier.parse("lbc:santofact_cube").equals(entry.get(DataComponents.ITEM_MODEL)),
                "owned collection uses the cube Santofact icon");
        require(entry.getHoverName().getStyle().equals(ordinary.getHoverName().getStyle()),"owned collection name uses ordinary character-upgrade styling");
        var description=entry.get(DataComponents.LORE).lines().getFirst();
        require(description.getStyle().equals(ordinary.get(DataComponents.LORE).lines().getFirst().getStyle())
                &&description.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                &&text.getKey().equals("skywars2.santofact.collection_description"),"owned collection has the requested description in ordinary gray non-italic lore");
        gui.click(17,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);gui=(SimpleGui)SguiUtils.getCurrentGui(f.owner);
        var artifact=gui.getGuiElement(0).getItemStack();
        require(artifact.getHoverName().equals(SantofactIcons.artifact(high).getHoverName()),"highest quality first across all pages");
        require(artifact.getHoverName().getStyle().equals(ordinary.getHoverName().getStyle()),"artifact title matches regular character-upgrade white non-italic name");
        var lore=artifact.get(DataComponents.LORE).lines();
        for(int i=0;i<3;i++)require(lore.get(i).getStyle().equals(ordinary.get(DataComponents.LORE).lines().getFirst().getStyle())
                &&lore.get(i).getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                &&text.getKey().equals("skywars2.santofact.perk_effect"),"all effects use ordinary description styling, including the negative one");
        require(lore.size()==6&&!lore.get(3).getStyle().isItalic(),"quality follows the effects, then two real statistic rows");
        require(lore.get(4).getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents pick&&pick.getKey().equals("pick_rate")
                &&lore.get(5).getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents win&&win.getKey().equals("win_rate"),"artifact statistics are the last two authored rows");
        require(gui.getGuiElement(17)!=null&&gui.getGuiElement(26)!=null,"collection has 18 real items and next page");
        gui.click(26,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        gui=(SimpleGui)SguiUtils.getCurrentGui(f.owner);
        require(gui.getGuiElement(0)!=null&&gui.getGuiElement(1)!=null&&gui.getGuiElement(25)!=null,"second collection page has remaining owned items and previous");
        require(gui.getGuiElement(1).getItemStack().getHoverName().equals(SantofactIcons.artifact(low).getHoverName())
                &&originalOrder.equals(p.newYearDrops),"lowest quality last without reordering saved inventory");
        p.santofactSlots[0]=NewYearDrops.read(p).get(18).id();gui=menu(f,GameMenus.Page.SANTOFACTS);
        var selected=gui.getGuiElement(0).getItemStack();
        require(Boolean.TRUE.equals(selected.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE))
                &&selected.get(DataComponents.LORE).lines().getFirst().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                &&text.getKey().equals("swrg.gui.select"),"equipped artifact reuses ordinary selected label and glint");
        Arrays.fill(p.santofactSlots,null);
        f.owner.closeContainer();
    }
    private static void cases(WoolBucketChecks.Fixture f) {
        var game=f.game;var p=game.players().get(f.owner.getUUID());var cases=game.cases();
        game.config().eventNewYear=true;p.newYearDrops="[]";p.casePending="";int total=0,artifacts=0;LbcCases.Token chosen=null;
        for(int n=0;n<12;n++) {
            p.keys[4]=1;require(cases.open(f.owner,4),"Santa native opening accepted");
            var pending=JSON.fromJson(p.casePending,LbcCases.Pending.class);
            for(var token:pending.strip()) {
                total++;if(token.seasonal()!=null&&NewYearDrops.ARTIFACT.equals(token.seasonal().kind())){artifacts++;chosen=token;
                    require(token.seasonal().artifact().quality()>=1,"Santa strip has no artifacts below Q1");
                    require(token.seasonal().artifact().effects().size()==3,"frozen procedural token bypasses ordinary compensation");}
            }
            String image=p.casePending;cases.onJoin(f.owner);
            require(image.equals(p.casePending),"accepted Santa strip rehydrates without reroll");
            p.casePending="";cases.onLeave(f.owner);
        }
        require(artifacts>total*.34&&artifacts<total*.62,"artifact family appears in about 47.77 percent of Santa slots");
        require(chosen!=null,"Santa contains artifact rewards");
        var payout=new LbcCases.Payout("new_year_drop:"+JSON.toJson(chosen.seasonal()),0,0,"skywars2.santofact.received",true);
        p.casePending=JSON.toJson(new LbcCases.Pending(2,4,java.util.Collections.nCopies(27,chosen),24,0,payout,false));
        int coins=p.coins,memcoins=p.memcoins;cases.onJoin(f.owner);cases.tick();
        require(NewYearDrops.find(p,chosen.seasonal().id()).equals(chosen.seasonal())&&p.coins==coins&&p.memcoins==memcoins,"artifact payout accumulates with no currency conversion");
        String owned=p.newYearDrops;cases.onLeave(f.owner);cases.onJoin(f.owner);cases.tick();
        require(p.newYearDrops.equals(owned),"paid Santa journal never grants again on rejoin");
        p.casePending="";cases.onLeave(f.owner);
        game.config().eventNewYear=false;p.keys[4]=1;require(cases.open(f.owner,4),"ordinary case4 still opens");
        require(JSON.fromJson(p.casePending,LbcCases.Pending.class).strip().stream().noneMatch(t->t.seasonal()!=null),"seasonal artifacts restricted to New Year Santa");
        p.casePending="";cases.onLeave(f.owner);
    }
    private static void upgrader(WoolBucketChecks.Fixture f,boolean success) throws Exception {
        var game=f.game;var p=game.players().get(f.owner.getUUID());var service=game.menus().newDrop();
        long opening=cues(f.client,"open"),losses=cues(f.client,"loss"),ticks=cues(f.client,"spin"),wins=cues(f.client,"win");
        long audience=cues(f.audience,null);
        p.newYearDrops="[]";p.newYearUpgradePending="";var input=baseline();NewYearDrops.grant(p,input);
        p.santofactSlots[0]=input.id();
        p.savedBuilds="[{\"name\":\"Santa fixture\",\"santofacts\":[\""+input.id()+"\"],\"futureField\":{\"kept\":true}}]";
        String savedBuild=p.savedBuilds;
        var gui=menu(f,GameMenus.Page.CASES);gui.click(5,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        var first=dialog(f);require(first instanceof NoticeDialog,"next free case slot opens native icon canvas with fixed Close footer");
        require(cues(f.client,"open")==opening+1,"actual Cases entry plays opening once to owner");
        var pick=action(dialog(f),"pick",0);click(f,pick);
        int packetCount=f.client.packets().size();click(f,pick);require(f.client.packets().size()==packetCount,"stale nonce cannot change selection");
        click(f,action(dialog(f),"target",0));
        var offer=dialog(f);require(wheel(offer).sector()==NewDropRoulette.sector(SantofactMath.chance(1,2)),"preview sector corresponds to exact quoted odds");
        require(cues(f.client,"open")==opening+1&&cues(f.client,"spin")==ticks,"selection and preview never replay opening or begin spin audio");
        var roll=action(offer,"roll",0);String inventory=p.newYearDrops;
        f.audience.listener.handleCustomClickAction(new ServerboundCustomClickActionPacket(roll,Optional.empty()));
        require(p.newYearDrops.equals(inventory)&&p.newYearUpgradePending.isEmpty(),"foreign authenticated connection cannot use owner capability");
        // The native atomic-temp path is deliberately made an empty directory, then removed.
        Path temporary=Path.of("config/luckywars/players.json.tmp");require(!Files.exists(temporary),"exclusive absent atomic-temp path");
        Files.createDirectory(temporary);
        try{
            click(f,roll);require(p.newYearDrops.equals(inventory)&&p.newYearUpgradePending.isEmpty(),"failed acceptance restores input and exact journal");
            require(input.id().equals(p.santofactSlots[0])&&p.savedBuilds.equals(savedBuild),"failed debit restores equipped identity and every saved build exactly");
            require(!action(dialog(f),"roll",0).equals(roll),"failed save refreshes the open canvas with a new usable capability");
            require(cues(f.client,"spin")==ticks&&cues(f.client,"loss")==losses&&cues(f.client,"win")==wins,"failed debit never starts spin or result cues");
        }
        finally{Files.deleteIfExists(temporary);}
        service.open(f.owner);click(f,action(dialog(f),"pick",0));
        click(f,action(dialog(f),"target",0));roll=action(dialog(f),"roll",0);
        double chance=SantofactMath.chance(1,2);long seed=0;
        while((RandomSource.create(seed).nextDouble()<chance)!=success&&seed<10000)seed++;
        require(seed<10000,"bounded deterministic native outcome control");f.owner.getRandom().setSeed(seed);click(f,roll);
        require(NewYearDrops.find(p,input.id())==null&&!p.newYearUpgradePending.isEmpty(),"accepted attempt durably consumes input before animation");
        require(p.santofactSlots[0]==null&&!p.savedBuilds.contains(input.id())
                &&p.savedBuilds.contains("futureField")&&p.savedBuilds.contains("kept"),
                "debit frees shared upgrade slot and removes saved references while preserving future build data");
        var pending=JSON.fromJson(p.newYearUpgradePending,NewDropUpgrader.Pending.class);
        require((pending.output()!=null)==success&&pending.targetQuality()==2,"committed hidden output uses requested quality and actual chance");
        require(PlayerStore.load().get(f.owner.getUUID()).newYearUpgradePending.equals(p.newYearUpgradePending),"accepted debit and frozen outcome survive native disk reload");
        String committed=p.newYearUpgradePending;click(f,roll);require(p.newYearUpgradePending.equals(committed),"double click cannot reroll committed outcome");
        require(pending.version()==2&&NewDropRoulette.duration(pending.version())==100,"new wheel has five-second timeline");
        require(cues(f.client,"spin")==ticks+1&&cues(f.client,"spin_tick")==0,"committed wheel starts one private track without legacy clicks");
        require(wheel(nativeDialog(f)).equals(NewDropRoulette.frame(pending)),"real animation packet carries initial frame");
        var caption=((net.minecraft.server.dialog.body.PlainMessage)nativeDialog(f).common().body().get(1)).contents();
        require(caption.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tr
                &&tr.getKey().equals("skywars2.upgrader.roulette_chance")&&caption.getSiblings().isEmpty(),
                "spinning wheel shows only the success chance");
        NewDropGuiChecks.export(f,"spinning");
        require(NewDropGuiChecks.actions(nativeDialog(f)).noneMatch(id->id.getPath().contains("/pick/")||id.getPath().contains("/target/")||id.getPath().contains("/roll/")),"committed canvas disables all input/target/roll actions");
        int previous=0,previousDelta=360;
        for(int phase=0;phase<100;phase++) {
            var step=new NewDropUpgrader.Pending(2,pending.token(),pending.input(),1,2,pending.output(),phase);
            int angle=NewDropRoulette.frame(step).pointer();
            if(phase>0){int delta=Math.floorMod(angle-previous,360);require(delta<=previousDelta+1,"monotone eased deceleration with pixel rounding");previousDelta=delta;}
            previous=angle;
        }
        var frames=new java.util.HashSet<NewDropRoulette.Frame>();
        int advances=0;
        for(;advances<12;advances++){service.tick();frames.add(wheel(nativeDialog(f)));}
        NewDropGuiChecks.export(f,"spinning-mid");
        require(frames.size()>=10,"server delivers changing native frames at tick cadence");
        require(cues(f.client,"spin")==ticks+1,"wheel projection never restarts the roulette music");
        String paused=p.newYearUpgradePending;long beforePause=cues(f.client,"spin");
        f.pause();try{service.tick();service.tick();require(p.newYearUpgradePending.equals(paused)
                &&cues(f.client,"spin")==beforePause&&stops(f.client,"spin.2_0")>0,"Time Stop pauses both committed wheel and its private track");}
        finally{f.thaw();}
        var rolling=(NoticeDialog)nativeDialog(f);
        require(rolling.onCancel().equals(rolling.action().action()),"Escape and Close use the same authenticated cancellation action");
        // Recovery of a persisted journal after a crash differs from an orderly logout.
        String resumed=p.newYearUpgradePending;
        service.joined(f.owner);
        require(p.newYearUpgradePending.equals(resumed),"rejoin preserves hidden accepted outcome and current phase exactly");
        service.open(f.owner);
        require(soundIds(f.client).contains(Identifier.parse("skywars2:ui.new_drop.spin.2_12")),"reopen resumes audio at committed phase12 instead of replaying its intro");
        require(SmokeVolumeChecks.flatten(f.client.packets()).stream()
                .filter(net.minecraft.network.protocol.game.ClientboundSoundPacket.class::isInstance)
                .map(net.minecraft.network.protocol.game.ClientboundSoundPacket.class::cast)
                .filter(packet->packet.getSound().value().location().toString().startsWith("skywars2:ui.new_drop.spin."))
                .allMatch(packet->packet.getVolume()==.21f),"initial and resumed spins use 30 percent of old volume");
        require(wheel(nativeDialog(f)).equals(NewDropRoulette.frame(JSON.fromJson(resumed,NewDropUpgrader.Pending.class))),"reopen resumes current angle without a new roll");
        for(;advances<99;advances++)service.tick();
        require(NewYearDrops.read(p).isEmpty(),"no output becomes owned before 100 animation advances");
        var stop=wheel(nativeDialog(f));
        require((stop.pointer()<stop.sector())==success,"final marker stops in gold exactly for the committed successful outcome");
        long heldTicks=cues(f.client,"spin");service.open(f.owner);
        require(cues(f.client,"spin")==heldTicks+1&&soundIds(f.client).getLast().equals(Identifier.parse("skywars2:ui.new_drop.spin.2_99")),"held-frame reopening uses only the last50ms of the track");
        Files.createDirectory(temporary);
        try{service.tick();require(!p.newYearUpgradePending.isEmpty()&&NewYearDrops.read(p).isEmpty(),"settlement IO failure retains frozen attempt without award/refund");}
        finally{Files.deleteIfExists(temporary);}
        require(cues(f.client,"loss")==losses&&cues(f.client,"win")==wins,"both result cues wait for successful durable settlement");
        service.joined(f.owner);service.tick();
        require(p.newYearUpgradePending.isEmpty()&&NewYearDrops.read(p).size()==(success?1:0),"success grants exactly one new artifact; failure loses input");
        if(success)require(NewYearDrops.read(p).getFirst().equals(pending.output())&&!pending.output().id().equals(input.id()),"exact frozen new stats/shape/color awarded without reroll");
        String settled=p.newYearDrops;service.joined(f.owner);service.tick();click(f,roll);
        require(settled.equals(p.newYearDrops),"settled receipt never pays twice after reconnect/replay");
        require(cues(f.client,"loss")==losses+(success?0:1),"settled failed attempt plays violin once, success never does");
        require(cues(f.client,"win")==wins+(success?1:0),"provided victory cue plays exactly once only after durable success");
        require(cues(f.audience,null)==audience,"nearby player receives no private upgrader sound packets");
        // A pending journal written by the previous release must still settle after tick 40.
        p.newYearUpgradePending=JSON.toJson(new NewDropUpgrader.Pending(1,UUID.randomUUID().toString(),input.id(),1,2,null,38));
        service.joined(f.owner);service.tick();
        require(!p.newYearUpgradePending.isEmpty(),"legacy journal reaches phase39 without early settlement");
        service.tick();require(p.newYearUpgradePending.isEmpty()&&settled.equals(p.newYearDrops),"legacy40-tick journal is completed once with no reroll");
        f.owner.closeContainer();service.left(f.owner);
    }

    private static long cues(RegenerationBeltChecks.ScheduledClient client,String name) {
        return SmokeVolumeChecks.flatten(client.packets()).stream()
                .filter(p->p instanceof net.minecraft.network.protocol.game.ClientboundSoundPacket sound
                        &&sound.getSound().value().location().toString().startsWith("skywars2:ui.new_drop.")
                        &&(name==null||sound.getSound().value().location().getPath().equals("ui.new_drop."+name)
                        ||name.equals("spin")&&sound.getSound().value().location().getPath().startsWith("ui.new_drop.spin."))).count();
    }
    private static List<Identifier> soundIds(RegenerationBeltChecks.ScheduledClient client) {
        return SmokeVolumeChecks.flatten(client.packets()).stream()
                .filter(net.minecraft.network.protocol.game.ClientboundSoundPacket.class::isInstance)
                .map(net.minecraft.network.protocol.game.ClientboundSoundPacket.class::cast)
                .map(p->p.getSound().value().location()).toList();
    }
    private static long stops(RegenerationBeltChecks.ScheduledClient client,String name) {
        return SmokeVolumeChecks.flatten(client.packets()).stream().filter(p->p instanceof net.minecraft.network.protocol.game.ClientboundStopSoundPacket stop
                &&Identifier.parse("skywars2:ui.new_drop."+name).equals(stop.getName())).count();
    }
    private static List<Integer> goldFrames(net.minecraft.server.dialog.Dialog dialog) {
        return NewDropGuiChecks.contents(dialog).filter(c->c.getStyle().getFont().equals(
                new net.minecraft.network.chat.FontDescription.Resource(me.skywars2.game.gui.NewDropCanvas.REWARD_FONT)))
                .flatMapToInt(c->c.getString().chars()).filter(c->c>=0xE000&&c<0xE000+24).boxed().toList();
    }
    private static void rewardHighlight(WoolBucketChecks.Fixture f) {
        var game=f.game;var p=game.players().get(f.owner.getUUID());var service=game.menus().newDrop();
        service.left(f.owner);p.newYearDrops="[]";p.newYearUpgradePending="";p.newYearUpgradeReceipt="";
        for(int i=0;i<me.skywars2.game.gui.NewDropCanvas.PAGE_SIZE+3;i++)NewYearDrops.grant(p,baseline());
        var input=baseline();var output=NewYearDrops.Drop.artifact(Santofact.generate(new Random(197),2,t->SantofactIcons.supported(f.owner,t)));
        p.newYearUpgradePending=JSON.toJson(new NewDropUpgrader.Pending(2,UUID.randomUUID().toString(),input.id(),1,2,output,99));
        service.joined(f.owner);service.open(f.owner);service.tick();
        var first=nativeDialog(f);require(goldFrames(first).equals(java.util.stream.IntStream.range(0xE000,0xE018).boxed().toList()),"success automatically opens output page with one golden reward border");
        var pick=action(first,"pick",3);var source=p.newYearDrops;
        NewDropGuiChecks.export(f,"reward");
        int idlePackets=f.client.packets().size();
        for(int i=0;i<100;i++)service.tick();
        require(f.client.packets().size()==idlePackets,"visible gold animation never reopens the idle dialog or resets scrolling");
        click(f,pick);require(NewDropGuiChecks.actions(nativeDialog(f)).anyMatch(id->id.getPath().endsWith("/target/0"))
                &&goldFrames(nativeDialog(f)).size()==24,"pre-animation click still selects the new artifact with gold mark intact");
        click(f,action(nativeDialog(f),"page",0));require(goldFrames(nativeDialog(f)).isEmpty(),"mark follows identity and never jumps to same slot on another page");
        int packets=f.client.packets().size();for(int i=0;i<4;i++)service.tick();
        require(f.client.packets().size()==packets,"offscreen reward does not stream redundant dialog updates");
        click(f,action(nativeDialog(f),"page",1));require(goldFrames(nativeDialog(f)).size()==24,"paging back restores only the correct identity's golden mark");
        require(p.newYearDrops.equals(source),"reward animation never mutates inventory");
        for(int page=1;page<=4;page++)click(f,action(nativeDialog(f),"offers",page));
        click(f,action(nativeDialog(f),"target",42));long stoppedLoss=stops(f.client,"loss"),stoppedWin=stops(f.client,"win");
        click(f,action(nativeDialog(f),"roll",0));
        require(stops(f.client,"loss")==stoppedLoss+1&&stops(f.client,"win")==stoppedWin+1
                &&goldFrames(nativeDialog(f)).isEmpty(),"repeat committed deposit stops any still-playing result cue and retires old highlight");
        var attempt=JSON.fromJson(p.newYearUpgradePending,NewDropUpgrader.Pending.class);
        p.newYearUpgradePending=JSON.toJson(new NewDropUpgrader.Pending(2,attempt.token(),attempt.input(),attempt.inputQuality(),attempt.targetQuality(),null,99));
        service.tick();
        var lost=nativeDialog(f);
        require(lost.common().body().size()==2&&NewDropGuiChecks.contents(lost).anyMatch(c->c.getContents() instanceof
                net.minecraft.network.chat.contents.TranslatableContents text&&text.getKey().equals("skywars2.upgrader.lost")
                &&net.minecraft.network.chat.TextColor.fromLegacyFormat(net.minecraft.ChatFormatting.DARK_RED).equals(c.getStyle().getColor())),
                "loss replaces instructions with dark red message");
        action(lost,"page",0);action(lost,"offers",3);action(lost,"target",42);
        NewDropGuiChecks.export(f,"loss");
        click(f,action(lost,"pick",0));
        action(nativeDialog(f),"roll",0);
        require(wheel(nativeDialog(f)).sector()==NewDropRoulette.sector(SantofactMath.chance(1,200)),
                "next deposit keeps sound target and both pages after loss");
        click(f,action(nativeDialog(f),"close",0));service.left(f.owner);f.owner.closeContainer();
    }
    private static void exhaustedNavigation(WoolBucketChecks.Fixture f) throws Exception {
        var p=f.game.players().get(f.owner.getUUID());var service=f.game.menus().newDrop();
        p.newYearDrops="[]";p.newYearUpgradePending="";service.left(f.owner);
        long opening=cues(f.client,"open");service.open(f.owner);
        require(SguiUtils.getCurrentGui(f.owner) instanceof SimpleGui gui&&gui.getGuiElement(4)!=null
                &&(gui.getGuiElement(5)!=null)==f.game.config().eventNewYear
                &&cues(f.client,"open")==opening,"exhausted direct opening returns Cases without playing intro");
        var input=baseline();p.newYearUpgradePending=JSON.toJson(new NewDropUpgrader.Pending(2,
                UUID.randomUUID().toString(),input.id(),1,2,null,99));
        service.joined(f.owner);service.open(f.owner);long losses=cues(f.client,"loss");
        service.tick();require(p.newYearUpgradePending.isEmpty()&&NewYearDrops.read(p).isEmpty()
                &&SguiUtils.getCurrentGui(f.owner) instanceof SimpleGui gui&&gui.getGuiElement(4)!=null
                &&(gui.getGuiElement(5)!=null)==f.game.config().eventNewYear,
                "last visible failed input automatically returns to Cases");
        require(cues(f.client,"loss")==losses+1,"Cases return retains the one-shot private loss cue");
        service.tick();require(cues(f.client,"loss")==losses+1,"settled receipt cannot replay loss cue");
        p.newYearUpgradePending=JSON.toJson(new NewDropUpgrader.Pending(2,
                UUID.randomUUID().toString(),input.id(),1,2,null,0));
        service.joined(f.owner);service.open(f.owner);click(f,action(dialog(f),"close",0));
        require(p.newYearUpgradePending.isEmpty()&&SguiUtils.getCurrentGui(f.owner) instanceof SimpleGui,
                "Escape/Close settles frozen loss immediately and returns Cases without animation wait");
        f.owner.closeContainer();service.tick();
        require(SguiUtils.getCurrentGui(f.owner)==null,"settlement respects an already closed viewer");
        var result=NewYearDrops.Drop.artifact(Santofact.generate(new Random(117),2,
                t->SantofactIcons.supported(f.owner,t)));
        p.newYearUpgradePending=JSON.toJson(new NewDropUpgrader.Pending(2,
                UUID.randomUUID().toString(),input.id(),1,2,result,0));
        service.joined(f.owner);service.open(f.owner);click(f,action(dialog(f),"close",0));
        require(p.newYearUpgradePending.isEmpty()&&NewYearDrops.find(p,result.id()).equals(result),
                "closing also delivers exact frozen successful output immediately");
        String awarded=p.newYearDrops;
        p.newYearUpgradePending=JSON.toJson(new NewDropUpgrader.Pending(2,
                UUID.randomUUID().toString(),input.id(),1,2,null,0));
        service.joined(f.owner);service.open(f.owner);
        Path temporary=Path.of("config/luckywars/players.json.tmp");Files.createDirectory(temporary);
        try {
            var begin=GameController.class.getDeclaredMethod("begin",List.class);begin.setAccessible(true);
            var stage=f.game.stage();begin.invoke(f.game,List.of(f.owner,f.other));
            require(f.game.stage()==stage&&!p.newYearUpgradePending.isEmpty()&&p.newYearDrops.equals(awarded),
                    "actual game-start boundary rejects transition when frozen result cannot commit");
        } finally {Files.deleteIfExists(temporary);}
        require(service.finishBeforeMatch()&&p.newYearUpgradePending.isEmpty()&&p.newYearDrops.equals(awarded),
                "match-start retry settles before loadout/statistics capture with no reroll");
        for(boolean success:new boolean[]{true,false}) {
            var prize=success?baseline():null;
            p.newYearUpgradePending=JSON.toJson(new NewDropUpgrader.Pending(2,
                    UUID.randomUUID().toString(),input.id(),1,1,prize,1));
            service.joined(f.owner);service.open(f.owner);
            int count=NewYearDrops.read(p).size();
            service.left(f.owner);
            require(p.newYearUpgradePending.isEmpty()&&NewYearDrops.read(p).size()==count+(success?1:0)
                    &&(!success||prize.equals(NewYearDrops.find(p,prize.id()))),"logout settles frozen outcome immediately");
            String paid=p.newYearDrops,receipt=p.newYearUpgradeReceipt;
            service.left(f.owner);service.joined(f.owner);service.tick();
            require(paid.equals(p.newYearDrops)&&receipt.equals(p.newYearUpgradeReceipt),"no replay on next login");
        }
    }
    private static void spectatorBoundary(WoolBucketChecks.Fixture f)throws Exception {
        var game=f.game;var p=game.players().get(f.owner.getUUID());var service=game.menus().newDrop();
        var finish=GameController.class.getDeclaredMethod("finishRolls");finish.setAccessible(true);
        game.spectators().enter(f.owner);
        try {
            require(game.isObserver(f.owner)&&!game.canUseMenus()&&game.canUseMenus(f.owner),"spectator during match end");
            for(int cost:new int[]{1,10}) {
                p.keys[1]=cost;
                require(cost==1?game.cases().open(f.owner,1):game.cases().openTen(f.owner,1),"spectator accepts case");
                var prize=baseline();
                p.newYearUpgradePending=JSON.toJson(new NewDropUpgrader.Pending(2,UUID.randomUUID().toString(),
                        UUID.randomUUID().toString(),1,1,prize,3));
                service.joined(f.owner);service.open(f.owner);
                require((boolean)finish.invoke(game),"shared transition settles spectator rolls");
                var disk=me.skywars2.game.players.PlayerStore.load().get(f.owner.getUUID());
                require(disk.casePending.isEmpty()&&disk.newYearUpgradePending.isEmpty()&&disk.keys[1]==0
                        &&prize.equals(NewYearDrops.find(disk,prize.id())),"both payouts durable before spectator reset");
            }
        } finally { game.spectators().remove(f.owner); }
    }
    public static void run(GameController game) {
        try(var f=new WoolBucketChecks.Fixture(game,false)) {
            var profileImage=new MatchValueSnapshot(game.players().get(f.owner.getUUID()));
            var stage=GameController.class.getDeclaredField("stage");stage.setAccessible(true);
            var ready=GameController.class.getDeclaredField("lobbyReady");ready.setAccessible(true);
            var oldStage=game.stage();boolean oldReady=ready.getBoolean(game);
            try {
                f.prepareParticipants();stage.set(game,GameController.Stage.LOBBY);ready.setBoolean(game,true);
                var p=game.players().get(f.owner.getUUID());p.newYearUpgradePending="";p.newYearUpgradeReceipt="";
                Arrays.fill(p.santofactSlots,null);storage(p);crystalLayers(f);revisedTraits(f);perks(f);collection(f);cases(f);NewDropGuiChecks.run(f);
                upgrader(f,true);upgrader(f,false);exhaustedNavigation(f);rewardHighlight(f);
                NewDropGuiChecks.batches(f);
                stage.set(game,GameController.Stage.ENDING);spectatorBoundary(f);
            } finally {
                game.lbc().clear(f.owner);profileImage.restore();game.menus().newDrop().left(f.owner);
                game.cases().onLeave(f.owner);f.owner.closeContainer();stage.set(game,oldStage);ready.setBoolean(game,oldReady);
            }
        } catch(Exception error){throw new IllegalStateException("Santofact native fixture",error);}
        SkyWars2.LOGGER.info("[check] PASS santofacts-native (native attributes/mana/shared slots, collection pages, Santa frozen payouts, native dialog codec/auth/nonces, hidden targets, durable debit/100-tick eased roulette, exact final gold boundary, legacy40-tick compatibility, rejoin/replay and checked disk rollback)");
    }
}
