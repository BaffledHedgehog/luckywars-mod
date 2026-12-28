package me.skywars2.game;

import me.skywars2.SkyWars2;
import me.skywars2.game.items.weapons.ranged.LbcShooters;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Real native Snowball impacts and shared burst scheduling; no alternate damage simulation. */
public final class SnowballCannonChecks {
    private SnowballCannonChecks(){}
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("Snowball cannon: "+why);}
    private static void hit(Projectile shot,LivingEntity target){
        try{var method=Projectile.class.getDeclaredMethod("hitTargetOrDeflectSelf",HitResult.class);method.setAccessible(true);method.invoke(shot,new EntityHitResult(target));}
        catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
    }
    private static List<Snowball> shots(ServerPlayer owner){
        var result=new ArrayList<Snowball>();
        for(var e:owner.level().getAllEntities())if(e instanceof Snowball s&&!s.isRemoved()&&s.getOwner()==owner&&s.entityTags().contains(LbcShooters.CANNON_PROJECTILE_TAG))result.add(s);
        return result;
    }
    private static Snowball ordinary(ServerPlayer owner,LivingEntity target){
        var shot=new Snowball(owner.level(),owner,new ItemStack(Items.SNOWBALL));
        shot.setPos(target.position().add(0,1,-1));shot.setDeltaMovement(new Vec3(0,0,2));
        require(owner.level().addFreshEntity(shot),"ordinary native snowball published");return shot;
    }
    private static void reset(LivingEntity target){target.removeAllEffects();target.setHealth(target.getMaxHealth());target.setAbsorptionAmount(0);target.damageCooldownTime=0;target.hurtTime=0;target.setInvulnerableTime(0);target.setDeltaMovement(Vec3.ZERO);}
    private static long feedback(RegenerationBeltChecks.ScheduledClient client){return client.packets().stream().filter(p->p instanceof ClientboundGameEventPacket e&&e.getEvent()==ClientboundGameEventPacket.PLAY_ARROW_HIT_SOUND).count();}
    public static void run(GameController game){
        var owner=game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha"));
        var other=game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestBeta"));
        require(game.playing()&&owner!=null&&other!=null&&game.allowDamage(owner)&&game.allowDamage(other),"two active participants");
        var saved=new GameChecks.WandThirdPlayerState(owner,game.items().mana());
        var otherSaved=new GameChecks.WandThirdPlayerState(other,game.items().mana());
        var shooters=game.items().shooters();var frost=game.items().frost();var level=game.maps().level();
        boolean offhand=game.config().offhandWands,skills=game.config().lbcSkills;
        var board=game.server().getScoreboard();var team=other.getTeam();
        var mobs=new ArrayList<LivingEntity>();var initial=Collections.newSetFromMap(new IdentityHashMap<Entity,Boolean>());level.getAllEntities().forEach(initial::add);
        var advancement=game.server().getAdvancements().get(Identifier.parse("lbc:true_advancements/event/new_year/snowball_cannon"));
        require(advancement!=null,"real cannon freeze advancement exists");
        var completed=new HashSet<String>();owner.getAdvancements().getOrStartProgress(advancement).getCompletedCriteria().forEach(completed::add);
        try(var client=new RegenerationBeltChecks.ScheduledClient(game,owner)){
            shooters.forget(owner);frost.clear(owner);frost.clear(other);
            game.config().offhandWands=true;game.config().lbcSkills=false;
            if(team!=null)board.removePlayerFromTeam(other.getScoreboardName(),team);
            owner.getInventory().clearContent();owner.getInventory().setSelectedSlot(0);owner.setGameMode(GameType.SURVIVAL);owner.removeAllEffects();owner.setNoGravity(true);
            owner.entityTags().removeAll(Set.of("developer","time_stopped","nomagic_active"));
            owner.teleportTo(level,32.5,260,32.5,Set.of(),0,0,true);owner.setDeltaMovement(Vec3.ZERO);
            other.teleportTo(level,40.5,260,32.5,Set.of(),0,0,true);other.setGameMode(GameType.SURVIVAL);
            game.items().mana().noMagic(owner,0);game.items().magic().inventoryChanged(owner);game.items().magic().flushCleansing();
            var gun=LbcShooters.SNOWBALL_CANNON.getDefaultInstance();
            require(gun.get(DataComponents.LORE).lines().stream().anyMatch(line->line.getContents() instanceof
                    net.minecraft.network.chat.contents.TranslatableContents tr&&tr.getKey().equals("new_year.snowball_cannon.lore.ammo")),"ammo requirement in authored lore");
            require(!gun.has(DataComponents.MAX_DAMAGE)&&gun.getMaxStackSize()==1,"cannon is single stack without accidental carrier durability");
            require(LbcShooters.isSnowballCannon(gun),"native identity matches");
            owner.setItemInHand(InteractionHand.MAIN_HAND,gun.copy());owner.setItemInHand(InteractionHand.OFF_HAND,gun.copy());
            owner.getInventory().setItem(12,new ItemStack(Items.SNOW_BLOCK,3));
            require(LbcShooters.snowballCannonAmmo(owner)==3,"HUD ammo reads ordinary inventory");
            var jammer=new net.minecraft.world.entity.Marker(EntityTypes.MARKER,level);
            jammer.setPos(owner.position());jammer.entityTags().add("stopper");game.items().magic().loaded(jammer);
            try{require(!shooters.use(owner,InteractionHand.MAIN_HAND)&&LbcShooters.snowballCannonAmmo(owner)==3,"anti-tech blocks firing before ammo debit");}
            finally{game.items().magic().unloaded(jammer);jammer.discard();}
            require(owner.gameMode.useItem(owner,level,owner.getOffhandItem(),InteractionHand.OFF_HAND) instanceof net.minecraft.world.InteractionResult.Success,"native offhand input starts dual burst");
            require(LbcShooters.snowballCannonAmmo(owner)==2,"one block for entire dual burst");
            owner.entityTags().add("time_stopped");shooters.tick();shooters.tick();
            require(shots(owner).isEmpty(),"Time Stop pauses paid burst");owner.entityTags().remove("time_stopped");
            for(int tick=1;tick<=5;tick++){
                require(!shooters.use(owner,InteractionHand.MAIN_HAND),"no retrigger before five ticks");
                shooters.tick();var current=shots(owner);require(current.size()==tick*2,"two independent snowballs every tick "+tick);
                for(var shot:current){require(shot.position().distanceTo(owner.getEyePosition().subtract(owner.getLookAngle().scale(.2)))<1e-8,"exact Pine eye-minus-look .2 origin");
                    var motion=shot.getDeltaMovement();require(Math.abs(motion.x)<=.3&&Math.abs(motion.y)<=.3&&motion.z>=1.7&&motion.z<=2.3,"same Pine component spread and speed2");}
            }
            var first=shots(owner);require(!first.get(0).getDeltaMovement().equals(first.get(1).getDeltaMovement()),"dual hands roll independent spread");
            require(owner.gameMode.useItem(owner,level,owner.getMainHandItem(),InteractionHand.MAIN_HAND) instanceof net.minecraft.world.InteractionResult.Success,"native held-use retrigger exactly after five ticks");
            require(LbcShooters.snowballCannonAmmo(owner)==1,"second burst consumes one additional block");
            shooters.tick();require(shots(owner).size()==14,"sixth old pulse and first new pulse coexist");
            for(int i=0;i<5;i++)shooters.tick();require(shots(owner).size()==28,"old eighth pulse plus six pulses of the new burst, two hands");
            shooters.tick();require(shots(owner).size()==30,"seventh new pulse, two hands");
            shooters.tick();require(shots(owner).size()==32,"eight pulses per burst, two hands");
            shooters.tick();require(shots(owner).size()==32,"no ninth pulse");
            var cow=new Cow(EntityTypes.COW,level);cow.setPos(36.5,260,36.5);cow.setNoAi(true);cow.setNoGravity(true);cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);cow.setHealth(1000);mobs.add(cow);require(level.addFreshEntity(cow),"native target publication");
            var all=shots(owner);reset(cow);
            var field=new net.minecraft.world.entity.Marker(EntityTypes.MARKER,level);
            field.setPos(cow.position());field.entityTags().add("stopper");field.entityTags().add("stopper_magic");game.items().magic().loaded(field);
            try{hit(all.get(0),cow);}
            finally{game.items().magic().unloaded(field);field.discard();}
            require(cow.getHealth()==998&&cow.getLastDamageSource().is(DamageTypes.FREEZE)&&cow.hurtTime==10&&frost.cold(cow)==1,"native FREEZE2, hurtTime and exactly one cold");
            hit(all.get(1),cow);require(cow.getHealth()==998&&frost.cold(cow)==2,"native hurt cooldown preserved, second contact still adds one cold");
            reset(cow);long before=feedback(client);var ordinary=ordinary(owner,cow);hit(ordinary,cow);
            require(cow.getHealth()==1000&&cow.hurtTime==10&&cow.getLastDamageSource().getDirectEntity()==ordinary&&cow.getDeltaMovement().horizontalDistance()>0,"ordinary zeroHP contact accepted with real native knockback");
            require(feedback(client)==before+1,"ordinary zeroHP native outgoing criterion produces exactly one hit feedback");
            // Existing global thrown-damage rules deliberately bypass cooldown. Keep those rules
            // for ordinary balls; the cannon uses FREEZE above and must respect hurtTime.
            require(ordinary.damageSources().thrown(ordinary,owner).is(net.minecraft.tags.DamageTypeTags.BYPASSES_COOLDOWN),"existing ordinary thrown damage tag preserved");
            var repeated=ordinary(owner,cow);hit(repeated,cow);require(cow.getHealth()==1000&&feedback(client)==before+2,"each ordinary zeroHP projectile produces exactly one native hit callback");
            var blaze=new Blaze(EntityTypes.BLAZE,level);blaze.setPos(37.5,260,37.5);blaze.setNoAi(true);mobs.add(blaze);require(level.addFreshEntity(blaze),"Blaze target publication");reset(blaze);float hp=blaze.getHealth();hit(ordinary(owner,blaze),blaze);require(blaze.getHealth()==hp&&blaze.hurtTime==10,"ordinary snowballs also leave Blaze HP unchanged");
            for(var criterion:advancement.value().criteria().keySet())owner.getAdvancements().revoke(advancement,criterion);
            reset(other);for(int i=0;i<9;i++)frost.add(other,owner);
            require(frost.cold(other)==90&&!owner.getAdvancements().getOrStartProgress(advancement).isDone(),"other cold does not award cannon achievement");
            var cause=game.items().indirectKills().coldCause(owner,true);
            for(int i=0;i<9;i++)frost.snowballCannonHit(other,owner,cause);
            require(frost.cold(other)==99&&!frost.isFrozen(other)&&!owner.getAdvancements().getOrStartProgress(advancement).isDone(),"99 cold is insufficient for cannon achievement");
            hit(all.get(2),other);require(frost.isFrozen(other)&&owner.getAdvancements().getOrStartProgress(advancement).isDone(),"actual cannon native impact freezes enemy player and awards criterion");
            shooters.forget(owner);require(shots(owner).isEmpty(),"owner forget removes paid bursts and in-flight cannon projectiles");
            owner.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);owner.setItemInHand(InteractionHand.OFF_HAND,gun.copy());
            require(shooters.use(owner,InteractionHand.OFF_HAND),"offhand alone can fire");shooters.tick();require(shots(owner).size()==1,"single offhand emits one snowball");
            shooters.forget(owner);require(LbcShooters.snowballCannonNeedsAmmo(owner)&&!shooters.use(owner,InteractionHand.OFF_HAND),"empty inventory cannot start unpaid burst");
            SkyWars2.LOGGER.info("[check] PASS snowball-cannon (eight native pulses, five-tick retrigger overlap, inventory ammo once per dual burst, independent Pine positions/spread, offhand, FREEZE2/hurt cooldown/+1 cold, actual enemy freeze award, ordinary zeroHP native acceptance/knockback/one feedback including Blaze)");
        }finally{
            shooters.forget(owner);frost.clear(owner);frost.clear(other);for(var mob:mobs){frost.clear(mob);mob.discard();}
            var cleanup=new ArrayList<Entity>();level.getAllEntities().forEach(cleanup::add);
            for(var entity:cleanup)if(!initial.contains(entity)&&entity instanceof Snowball)entity.discard();
            for(var criterion:advancement.value().criteria().keySet())if(completed.contains(criterion))owner.getAdvancements().award(advancement,criterion);else owner.getAdvancements().revoke(advancement,criterion);
            if(team!=null)board.addPlayerToTeam(other.getScoreboardName(),team);
            game.config().offhandWands=offhand;game.config().lbcSkills=skills;saved.restore(game);otherSaved.restore(game);
        }
    }
}
