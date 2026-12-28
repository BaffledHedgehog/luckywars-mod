package me.skywars2.game;

import java.util.*;
import me.skywars2.SkyWars2;
import me.skywars2.game.entities.LbcDimensionItems;
import me.skywars2.game.entities.mobs.hedgehogs.LbcHedgehogDimensions;
import me.skywars2.game.match.events.MatchEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Native vanilla-skill tick and accepted player-hit regressions from the November feedback. */
public final class VanillaSkillFeedbackChecks {
    private VanillaSkillFeedbackChecks(){}
    private static void require(boolean ok,String why){if(!ok)throw new IllegalStateException("Vanilla skill feedback: "+why);}
    public static void run(GameController game){
        try(var f=new WoolBucketChecks.Fixture(game,false)){
            f.prepareParticipants();f.move(f.owner,f.home.add(0,12,0));f.move(f.other,f.owner.position().add(0,0,2));
            game.config().vanillaSkills=true;game.config().ranked=true;
            game.events().restoreTimeline(new MatchEvents.Timeline(true,-1,-1));
            var profile=game.players().get(f.owner.getUUID());game.players().get(f.other.getUUID()).skill=0;
            var before=new HashSet<UUID>();for(var body:f.level.getAllEntities())before.add(body.getUUID());
            try{
                windDimensions(game,f);
                profile.skill=7;require(game.events().selectedSkill(f.owner)==7,"actual source skill gate accepts Furious");
                for(int health:new int[]{10,15,16}){
                    f.owner.removeAllEffects();f.owner.setHealth(health);game.events().tick();var effect=f.owner.getEffect(MobEffects.STRENGTH);
                    require(health==16?effect==null:effect!=null&&effect.getAmplifier()==(health==10?1:0)&&effect.getDuration()==60,
                            "native Furious preserves10/15HP thresholds and60ticks, with requested Strength II/I: health="+health+", actualHealth="+f.owner.getHealth()+", effect="+effect+", timeline="+game.events().checkpointTimeline()+", alive="+game.alivePlayers().contains(f.owner));
                }
                vampire(game,f);
                f.owner.removeAllEffects();f.owner.setHealth(1000);profile.skill=10;
                boolean hit=false;
                for(int attempt=0;attempt<64&&!hit;attempt++){
                    f.other.damageCooldownTime=0;f.other.setInvulnerableTime(0);f.other.setHealth(1000);f.other.setDeltaMovement(Vec3.ZERO);
                    f.owner.attack(f.other);
                    for(var body:f.level.getAllEntities())if(!before.contains(body.getUUID())&&body instanceof LightningBolt bolt){
                        require(bolt.position().distanceToSqr(f.other.position())<1e-8
                                &&bolt.position().distanceToSqr(f.owner.position())>1,"real outgoing Thunderer strike appears at actual damaged target");
                        hit=true;
                    }
                }
                require(hit,"at least one actual native50-percent Thunderer reaction within64 accepted attacks");
            }finally{for(var body:f.level.getAllEntities())if(!before.contains(body.getUUID()))f.own(body);}
        }
        SkyWars2.LOGGER.info("[check] PASS vanilla-skill-feedback (native wind acceleration and motion packets stop in Imprinted/Nexus and resume after return; ordinary Nether/End flight retained; Furious thresholds; direct melee Vampire independent 75/15 rolls; melee Thunderer targets victim)");
    }

    private static void vampire(GameController game,WoolBucketChecks.Fixture f){
        var owner=f.owner;
        game.players().get(owner.getUUID()).skill=11;
        require(game.events().selectedSkill(owner)==11,"ordinary Vampire selected");
        owner.removeAllEffects();
        var random=owner.getRandom();
        var physical=owner.damageSources().playerAttack(owner);
        var arrow=new Arrow(EntityTypes.ARROW,f.level);
        arrow.setOwner(owner);
        long both=-1;
        var outcomes=new BitSet(4);
        var boundaries=new BitSet(4);
        for(long seed=0;seed<10000&&(outcomes.cardinality()<4||boundaries.cardinality()<4);seed++){
            random.setSeed(seed);
            int regen=random.nextInt(100),heal=random.nextInt(100);
            int mask=(regen<75?1:0)|(heal<15?2:0);
            if(outcomes.get(mask)&&regen!=74&&regen!=75&&heal!=14&&heal!=15)continue;
            if(regen==74||regen==75)boundaries.set(regen-74);
            if(heal==14||heal==15)boundaries.set(heal-12);
            if(mask==3)both=seed;
            outcomes.set(mask);
            owner.removeAllEffects();random.setSeed(seed);
            game.events().onPlayerAttack(owner,f.other,physical,1);
            var received=owner.getEffect(MobEffects.REGENERATION);
            var instant=owner.getEffect(MobEffects.INSTANT_HEALTH);
            require(regen<75?received!=null&&received.getAmplifier()==1&&received.getDuration()==100:received==null,
                    "Vampire Regen II 100 ticks, percentile "+regen);
            require(heal<15?instant!=null&&instant.getAmplifier()==0&&instant.getDuration()==1:instant==null,
                    "Vampire instant heal I, percentile "+heal);
        }
        require(outcomes.cardinality()==4&&boundaries.cardinality()==4,"both independent rolls and threshold neighbours");
        owner.removeAllEffects();
        for(var source:List.of(owner.damageSources().arrow(arrow,owner),owner.damageSources().indirectMagic(owner,owner),physical)){
            random.setSeed(both);
            game.events().onPlayerAttack(owner,f.other,source,source==physical?0:1);
            require(!owner.hasEffect(MobEffects.REGENERATION)&&!owner.hasEffect(MobEffects.INSTANT_HEALTH),
                    "no Vampire procs from arrows, attributed magic or zero damage");
        }
    }

    private static void windDimensions(GameController game,WoolBucketChecks.Fixture f){
        var profile=game.players().get(f.owner.getUUID());profile.skill=12;
        require(game.events().selectedSkill(f.owner)==12,"actual source skill gate accepts Wind Runner");
        var initial=new Vec3(.02,-.05,.03);
        var at=f.owner.position();
        try{
            for(var key:List.of(f.level.dimension(),LbcHedgehogDimensions.IMPRINTED,f.level.dimension(),
                    LbcHedgehogDimensions.NEXUS,f.level.dimension(),Level.NETHER,Level.END,f.level.dimension())){
                var world=Objects.requireNonNull(game.server().getLevel(key),"native skill witness dimension");
                // Explicit isolated-fixture bootstrap, never a gameplay chunk-loading path.
                world.getChunkAt(BlockPos.containing(at));
                require(f.owner.teleportTo(world,at.x,at.y,at.z,Set.of(),0,0,true),"actual native flight transfer to "+key);
                f.client.acknowledge();f.owner.setNoGravity(true);f.owner.setOnGround(false);f.owner.setSprinting(true);
                f.owner.setDeltaMovement(initial);
                require(game.alivePlayers().contains(f.owner)&&game.canUseGameplayItems(f.owner),
                        "transferred player remains an active participant in "+key);
                int first=f.client.packets().size();game.events().tick();
                boolean ordinary=LbcDimensionItems.ordinary(world);
                var expected=ordinary?initial.add(0,-.01,.1):initial;
                require(f.owner.getDeltaMovement().distanceToSqr(expected)<1e-12,
                        "wind acceleration respects dimension without cancelling existing motion in "+key);
                boolean sent=f.client.packets().subList(first,f.client.packets().size()).stream()
                        .anyMatch(ClientboundSetEntityMotionPacket.class::isInstance);
                require(sent==ordinary,"wind motion packet is emitted only in ordinary dimensions: "+key);
            }
        }finally{
            f.owner.setSprinting(false);f.move(f.owner,at);
        }
    }
}
