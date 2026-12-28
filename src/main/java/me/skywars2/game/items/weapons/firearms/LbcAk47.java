package me.skywars2.game.items.weapons.firearms;

import eu.pb4.polymer.core.api.item.SimplePolymerItem;
import me.skywars2.game.GameController;
import me.skywars2.game.GameController.Stage;
import me.skywars2.game.combat.LbcAcceptedHits;
import me.skywars2.game.effects.magic.LbcOverload;
import me.skywars2.game.items.tmt.LbcTmtAbilities;
import me.skywars2.game.items.weapons.ranged.LbcGunAccuracy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import me.skywars2.game.combat.LbcIndirectKills;
import me.skywars2.game.presentation.projectiles.LbcParticleBatch;

/** Player AK-47 only; the Stalin boss has its own source behavior and is not a gun mode. */
public final class LbcAk47 {
    public static final Item ITEM=registerItem();
    private static final CompoundTag FLAG=flag("ak47"),FINITE=flag("finite");
    private static final TagKey<Block> INDESTRUCTIBLE=TagKey.create(Registries.BLOCK,
            Identifier.parse("minecraft:indestructible_very"));
    private final GameController game;
    // The source counter belongs to the player, including players who do not currently carry a gun.
    private final Map<UUID,ServerPlayer> counterOwners=new HashMap<>();

    public LbcAk47(GameController game) { this.game=game; }
    public static void register() { }
    private static CompoundTag flag(String name) { var tag=new CompoundTag(); tag.putInt(name,1); return tag; }
    private static Item registerItem() {
        var key=ResourceKey.create(Registries.ITEM,Identifier.parse("skywars2:ak47"));
        return Registry.register(BuiltInRegistries.ITEM,key,new SimplePolymerItem(new Item.Properties() {
            @Override public Identifier effectiveModel() { return Identifier.parse("lbc:ak47"); }
        }.setId(key).stacksTo(1).overrideDescription("AK-47")
                .component(DataComponents.INTERACT_ANIMATION,new net.minecraft.world.item.component.SwingAnimation(
                        net.minecraft.world.item.SwingAnimationType.NONE,6)),Items.CARROT_ON_A_STICK,true) {
            @Override public InteractionResult use(Level level,Player player,InteractionHand hand) {
                var controller=me.skywars2.SkyWars2.game();
                return controller!=null && player instanceof ServerPlayer owner
                        && controller.items().wands().use(owner,hand)?InteractionResult.SUCCESS:InteractionResult.FAIL;
            }
        });
    }
    public static boolean isAk47(ItemStack stack) {
        var data=stack.get(DataComponents.CUSTOM_DATA);
        return !stack.isEmpty() && (stack.is(ITEM) || data!=null && data.matchedBy(FLAG));
    }
    public static boolean isFinite(ItemStack stack) {
        var data=stack.get(DataComponents.CUSTOM_DATA);
        return isAk47(stack) && data!=null && data.matchedBy(FINITE);
    }
    public boolean use(ServerPlayer owner,InteractionHand hand) {
        if(!valid(owner)) return false;
        var gun=owner.getItemInHand(hand);
        if(!isAk47(gun)
                || hand==InteractionHand.OFF_HAND && !game.config().offhandWands
                || game.items().actionsBlocked(owner) || game.items().wands().inputTimeStopped(owner)
                || game.items().magic().mechanismSuppressedAt(owner.level(),owner.position())) return false;
        // (user) Each hand pays only for its own finite gun; both copies share the player's rounds.
        boolean finite=isFinite(gun);
        if(finite && ammo(owner)<1) return false;
        String epoch=game.items().epoch();
        var weapon=LbcTmtAbilities.outerCopy(gun);
        nativeRay(owner,LbcGunAccuracy.ak47(owner),null,160,weapon);
        // An accepted hit may synchronously end the match or remove the shooter.
        if(valid(owner) && game.items().currentEpoch(epoch)) {
            float yaw=owner.getYRot()+owner.getRandom().nextInt(9)-4;
            float pitch=owner.getXRot()+owner.getRandom().nextInt(5)-6;
            owner.forceSetRotation(yaw,false,pitch,false);
            LbcOverload.sound(owner,owner.position(),"minecraft:lbcsounds.shot",.5f,1,200,.05f);
        }
        if(finite && valid(owner) && game.items().currentEpoch(epoch)) setAmmo(owner,ammo(owner)-1);
        return true;
    }
    private boolean valid(ServerPlayer owner) {
        return owner!=null && owner.isAlive() && !owner.isRemoved() && !game.isObserver(owner)
                && owner.level()==game.maps().level() && game.canUseGameplayItems(owner)
                && game.stage()!=GameController.Stage.ENDING;
    }
    /** One gun engine: NPC collision is supplied explicitly; player policy is unchanged. */
    public void nativeRay(net.minecraft.world.entity.LivingEntity owner,Vec3 direction,
            java.util.function.Predicate<net.minecraft.world.entity.Entity> collision) {
        nativeRay(owner,direction,collision,160);
    }
    public void nativeRay(net.minecraft.world.entity.LivingEntity owner,Vec3 direction,
            java.util.function.Predicate<net.minecraft.world.entity.Entity> collision,double range) {
        nativeRay(owner,direction,collision,range,ItemStack.EMPTY);
    }
    private void nativeRay(net.minecraft.world.entity.LivingEntity owner,Vec3 direction,
            java.util.function.Predicate<net.minecraft.world.entity.Entity> collision,double range,ItemStack weapon) {
        var level=(net.minecraft.server.level.ServerLevel)owner.level();
        Vec3 origin=owner.getEyePosition();
        var originBlock=BlockPos.containing(origin);
        if(level.getChunkSource().getChunkNow(originBlock.getX()>>4,originBlock.getZ()>>4)==null) return;
        Vec3 end=origin.add(direction.scale(range));
        double suppression=game.items().magic().mechanismSuppressionFraction(level,origin,end);
        if(Double.isFinite(suppression))end=origin.lerp(end,suppression);
        var hit=owner instanceof ServerPlayer player && collision==null
                ?game.items().wands().firstHit(player,origin,end)
                :game.items().wands().firstHit(owner,origin,end,collision);
        // The field boundary wins a simultaneous native entity/block contact.
        if(hit!=null&&Double.isFinite(suppression)&&origin.distanceToSqr(hit.getLocation())>=origin.distanceToSqr(end)-1e-9)hit=null;
        if(hit!=null) end=hit.getLocation();
        trail(owner,origin,end);
        if(hit==null) return;
        var kills=game.items().indirectKills();
        var cause=owner instanceof ServerPlayer player && !weapon.isEmpty()?kills.itemCause(player,false,false,weapon):null;
        if(hit instanceof EntityHitResult entityHit) {
            var source=new DamageSource(owner.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE)
                    .getOrThrow(DamageTypes.ARROW),owner);
            if(entityHit.getEntity().hurtServer(level,kills.captureDamage(source,cause),9)
                    && cause!=null && owner instanceof ServerPlayer player)
                LbcAcceptedHits.projectileFeedback(game,player);
            sound(owner,end,"minecraft:entity.pig.hurt",1,1,0,0);
        } else if(hit instanceof BlockHitResult wall && level.getChunkSource().getChunkNow(
                wall.getBlockPos().getX()>>4,wall.getBlockPos().getZ()>>4)!=null) {
            Vec3 cloud=end.subtract(direction.scale(.4));
            level.sendParticles(ParticleTypes.CLOUD,cloud.x,cloud.y,cloud.z,1,0,0,0,.1);
            if(!level.getBlockState(wall.getBlockPos()).is(INDESTRUCTIBLE)) {
                try {
                    Runnable destroy=()->game.items().wands().destroyRubyCell(owner,wall.getBlockPos());
                    if(cause==null)kills.worldChanges(level,owner,!(owner instanceof ServerPlayer),destroy);
                    else kills.capturedWorldChanges(level,cause,destroy);
                } finally { kills.finishSupportRemoval(); }
            }
        }
        // No shieldHit: neither source AK ray has a shield_blockable marker.
    }
    public static void sound(net.minecraft.world.entity.LivingEntity owner,Vec3 at,String id,float volume,float pitch,
            double radius,float minimum) {
        if(owner instanceof ServerPlayer player) {LbcOverload.sound(player,at,id,volume,pitch,radius,minimum);return;}
        var sound=net.minecraft.core.Holder.direct(net.minecraft.sounds.SoundEvent.createVariableRangeEvent(Identifier.parse(id)));
        double audible=sound.value().getRange(volume);long seed=owner.getRandom().nextLong();
        for(var viewer:((net.minecraft.server.level.ServerLevel)owner.level()).getServer().getPlayerList().getPlayers()) {
            if(viewer.level()!=owner.level()) continue;
            double distance=viewer.position().distanceToSqr(at);
            if(radius>0 && distance>radius*radius) continue;
            var heard=at;float loudness=volume;
            if(distance>audible*audible) {
                if(minimum<=0) continue;
                heard=viewer.position().add(at.subtract(viewer.position()).normalize().scale(2));loudness=minimum;
            }
            viewer.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(sound,
                    net.minecraft.sounds.SoundSource.MASTER,heard.x,heard.y,heard.z,loudness,pitch,seed));
        }
    }
    /** Use the AK tracer and muzzle report without reopening combat after victory. */
    public void victoryShot(net.minecraft.world.entity.Mob actor) {
        if(!game.gingerbread().active()||!actor.isAlive())return;
        var origin=actor.getEyePosition();
        var end=origin.add(actor.getLookAngle().scale(24));
        var hit=game.items().wands().firstHit(actor,origin,end,e->false);
        trail(actor,origin,hit==null?end:hit.getLocation());
        sound(actor,actor.position(),"minecraft:lbcsounds.shot",.5f,1,200,.05f);
    }

    private void trail(net.minecraft.world.entity.LivingEntity owner,Vec3 origin,Vec3 end) {
        var level=(net.minecraft.server.level.ServerLevel)owner.level();
        Vec3 direction=end.subtract(origin).normalize();
        int samples=Math.min(801,(int)Math.floor(origin.distanceTo(end)/.2)+1);
        try(var ash=new LbcParticleBatch.Group(level,ParticleTypes.WHITE_ASH,0,0,false);var flame=new LbcParticleBatch.Group(level,ParticleTypes.SMALL_FLAME,0,0,false)){
for(int i=0;i<samples;i++) {
            Vec3 point=origin.add(direction.scale(i*.2));
            ash.add(point);
            if(owner.getRandom().nextInt(20)==0)
                flame.add(point);
        }
}
    }
    public int ammo(ServerPlayer owner) { return game.items().mana().score(owner,"hitbullet").get(); }
    public void setAmmo(ServerPlayer owner,int amount) {
        counterOwners.put(owner.getUUID(),owner);
        game.items().mana().score(owner,"hitbullet").set(amount);
    }
    /** Every positive accepted hit grants one round; burning over time cannot farm ammunition. */
    public void receivedDamage(ServerPlayer owner,DamageSource source,float acceptedDamage) {
        if(valid(owner) && acceptedDamage>0 && Float.isFinite(acceptedDamage)
                && !source.is(DamageTypes.ON_FIRE)) setAmmo(owner,ammo(owner)+1);
    }
    public void addPlayerCounters(ServerPlayer owner) { setAmmo(owner,ammo(owner)+1); }
    public void forget(ServerPlayer owner) {
        counterOwners.remove(owner.getUUID());
        var objective=game.server().getScoreboard().getObjective("hitbullet");
        if(objective!=null) game.server().getScoreboard().getOrCreatePlayerScore(owner,objective).set(0);
    }
    public void stop() {
        for(var owner:java.util.List.copyOf(counterOwners.values())) forget(owner);
        counterOwners.clear();
    }
}
