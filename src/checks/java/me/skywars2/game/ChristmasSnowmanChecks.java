package me.skywars2.game;

import java.util.ArrayList;
import me.skywars2.SkyWars2;
import me.skywars2.game.entities.mobs.summons.LbcChristmasSnowman;
import me.skywars2.mixin.mobs.SummonTargetAccess;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.Items;

/** Native target selectors and actual native ranged shots, rather than a parallel targeting simulation. */
public final class ChristmasSnowmanChecks {
    private ChristmasSnowmanChecks(){}
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("Christmas snowman: "+why);}
    public static void run(GameController game){
        try(var f=new AllGrimoireChecks.Fixture(game)){
            f.reset();var service=game.items().christmasSnowman();var summons=game.items().summons();
            kitMenu(game,f);
            var kit=game.lbc().rollTable(f.level,f.at,f.base.owner,"swrg:game/kit/christmas_snowman");
            require(kit.stream().filter(s->s.is(LbcChristmasSnowman.EGG)).mapToInt(s->s.getCount()).sum()==8,"ordinary kit eight eggs");
            require(kit.stream().filter(s->s.is(Items.SNOWBALL)).mapToInt(s->s.getCount()).sum()==64,"ordinary kit64 native snowballs");
            require(kit.stream().filter(s->s.is(Items.SNOWBALL)).allMatch(s->s.getComponents().equals(Items.SNOWBALL.getDefaultInstance().getComponents())),"kit snowballs carry only vanilla components");
            f.beta.setPos(f.at.add(0,0,9));
            require(service.spawn(f.base.owner,f.at.add(2,0,0)),"real body publication");
            var snow=(SnowGolem)summons.snapshot().stream().filter(e->e.entityTags().contains(LbcChristmasSnowman.TAG)).findFirst().orElseThrow();
            snow.setNoGravity(true);
            require(summons.owner(snow)==f.base.owner&&summons.friendly(f.base.owner,snow),"shared causal owner and friendship");
            require(!snow.isInvulnerable()&&snow.getHealth()==4,"native damageable four-health golem");
            require(!service.eligible(snow,f.base.owner)&&service.eligible(snow,f.beta),"owner protected and enemy player admitted");
            var cow=new Cow(EntityTypes.COW,f.level);cow.setPos(f.at.add(2,0,2));cow.setNoAi(true);cow.setNoGravity(true);require(f.level.addFreshEntity(cow),"native passive");
            var zombie=new Zombie(EntityTypes.ZOMBIE,f.level);zombie.setPos(f.at.add(2,0,5));zombie.setNoAi(true);zombie.setNoGravity(true);
            zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);zombie.setHealth(100);require(f.level.addFreshEntity(zombie),"native hostile");
            require(!service.eligible(snow,cow)&&service.eligible(snow,zombie),"passive excluded and hostile admitted");
            var targets=((SummonTargetAccess)snow).skywars2$summonTargets();
            for(int i=0;i<80&&snow.getTarget()==null;i++)targets.tick();
            require(snow.getTarget()==zombie,"native nearest hostile wins over farther enemy player and nearer passive");
            var shots=new ArrayList<Snowball>();
            for(var entity:f.level.getAllEntities())if(entity instanceof Snowball shot)shots.add(shot);
            snow.performRangedAttack(zombie,1);
            Snowball fired=null;
            for(var entity:f.level.getAllEntities())if(entity instanceof Snowball shot&&!shots.contains(shot)&&shot.getOwner()==snow){fired=shot;break;}
            require(fired!=null&&summons.owner(fired)==f.base.owner,"actual native snowball inherits causal player");
            var board=f.level.getScoreboard();var team=board.addPlayerTeam("snowman_fixture");
            var oldOwner=f.base.owner.getTeam();var oldBeta=f.beta.getTeam();
            try{
                board.addPlayerToTeam(f.base.owner.getScoreboardName(),team);board.addPlayerToTeam(f.beta.getScoreboardName(),team);
                require(!service.eligible(snow,f.beta),"native scoreboard ally excluded");
            }finally{
                board.removePlayerFromTeam(f.base.owner.getScoreboardName(),team);board.removePlayerFromTeam(f.beta.getScoreboardName(),team);
                if(oldOwner!=null)board.addPlayerToTeam(f.base.owner.getScoreboardName(),oldOwner);
                if(oldBeta!=null)board.addPlayerToTeam(f.beta.getScoreboardName(),oldBeta);board.removePlayerTeam(team);
            }
            fired.discard();cow.discard();zombie.discard();snow.discard();
        }
        SkyWars2.LOGGER.info("[check] PASS christmas-snowman (ordinary8 eggs64 vanilla snowballs, native nearest hostile/enemy target goal, passives/owner/allies excluded, damageable native body, actual native snowball causal ownership)");
    }
    private static void kitMenu(GameController game,AllGrimoireChecks.Fixture f){
        var owner=f.base.owner;var profile=game.players().get(owner.getUUID());
        String id="lbc:true_advancements/event/new_year/snowball_cannon";
        var advancement=java.util.Objects.requireNonNull(game.server().getAdvancements().get(net.minecraft.resources.Identifier.parse(id)));
        var completed=new java.util.HashSet<String>();owner.getAdvancements().getOrStartProgress(advancement).getCompletedCriteria().forEach(completed::add);
        boolean unlocked=profile.lbcUnlocks.remove(id),ranked=game.config().ranked,kits=game.config().vanillaKits;
        boolean debug=owner.entityTags().contains("skywars2.debug_perks");int selected=profile.kit;
        boolean op=game.server().getPlayerList().isOp(owner.nameAndId());
        try{
            if(!op)game.server().getPlayerList().op(owner.nameAndId());
            game.config().ranked=false;game.config().vanillaKits=true;profile.kit=0;
            for(var criterion:advancement.value().criteria().keySet())owner.getAdvancements().revoke(advancement,criterion);
            game.menus().openDebug(owner);owner.entityTags().remove("skywars2.debug_perks");
            game.menus().open(owner,me.skywars2.game.gui.GameMenus.Page.VANILLA_KITS_NEXT);
            require(game.canUseMenus(owner)&&!game.debugPerks(owner),"real ordinary GUI gate context");
            require(!me.skywars2.game.gui.OriginalGuiDesign.unlocked(owner,"swrg",3000,24,profile,game.config()),"achievement locks normal kit25");
            int before=f.base.recording.packets.size();click(owner,eu.pb4.sgui.api.ClickType.MOUSE_RIGHT);
            require(profile.kit==0,"right click cannot select locked kit");
            require(f.base.recording.packets.subList(before,f.base.recording.packets.size()).stream().anyMatch(p->
                    p instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat
                    &&chat.content().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                    &&text.getKey().equals("lbc.adv.event.new_year.snowball_cannon.lore")),"locked right click explains actual achievement in chat");
            for(var criterion:advancement.value().criteria().keySet())owner.getAdvancements().award(advancement,criterion);
            game.menus().open(owner,me.skywars2.game.gui.GameMenus.Page.VANILLA_KITS_NEXT);click(owner,eu.pb4.sgui.api.ClickType.MOUSE_LEFT);
            require(profile.kit==25,"real GUI callback selects unlocked ordinary kit");
            owner.closeContainer();owner.getInventory().clearContent();game.events().giveKit(owner);
            require(owner.getInventory().countItem(LbcChristmasSnowman.EGG)==8&&owner.getInventory().countItem(Items.SNOWBALL)==64,"actual match kit grant supplies8 eggs and64 snowballs");
            owner.getInventory().clearContent();
        }finally{
            owner.closeContainer();profile.kit=selected;game.config().ranked=ranked;game.config().vanillaKits=kits;
            for(var criterion:advancement.value().criteria().keySet())if(completed.contains(criterion))owner.getAdvancements().award(advancement,criterion);else owner.getAdvancements().revoke(advancement,criterion);
            if(unlocked)profile.lbcUnlocks.add(id);else profile.lbcUnlocks.remove(id);
            if(debug)owner.entityTags().add("skywars2.debug_perks");else owner.entityTags().remove("skywars2.debug_perks");
            if(!op)game.server().getPlayerList().deop(owner.nameAndId());
        }
    }
    private static void click(net.minecraft.server.level.ServerPlayer owner,eu.pb4.sgui.api.ClickType type){
        var gui=(eu.pb4.sgui.api.gui.SimpleGui)eu.pb4.sgui.api.SguiUtils.getCurrentGui(owner);
        java.util.Objects.requireNonNull(gui.getGuiElement(0)).getGuiCallback().click(0,type,net.minecraft.world.inventory.ContainerInput.PICKUP,gui);
    }
}
