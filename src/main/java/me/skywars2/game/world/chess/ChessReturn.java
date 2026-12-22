package me.skywars2.game.world.chess;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Durable return ticket. Inventory is never copied, cleared, or replaced by a chess party. */
record ChessReturn(ResourceKey<Level> level,Vec3 at,float yaw,float pitch,CompoundTag state) {
    ChessReturn {state=state.copy();}
    static ChessReturn capture(ServerPlayer player){
        var state=new CompoundTag();
        ChessReach.capture(player,state);
        state.putString("mode",player.gameMode().getName());state.putFloat("health",player.getHealth());
        state.putFloat("absorption",player.getAbsorptionAmount());state.putDouble("fall_distance",player.fallDistance);
        state.putBoolean("cunny_saturation",me.skywars2.SkyWars2.game().items().cunny().vitality().ownsSaturation(player));
        state.putInt("food",player.getFoodData().getFoodLevel());state.putFloat("saturation",player.getFoodData().getSaturationLevel());
        var food=net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,player.registryAccess());
        player.getFoodData().addAdditionalSaveData(food);state.put("food_data",food.buildResult());state.putInt("fire",player.getRemainingFireTicks());
        var abilities=player.getAbilities();state.putBoolean("invulnerable",abilities.invulnerable);
        state.putBoolean("greed_active",me.skywars2.game.skills.witch.LbcGreed.active(player));
        state.putBoolean("mayfly",abilities.mayfly);state.putBoolean("flying",abilities.flying);state.putBoolean("no_gravity",player.isNoGravity());
        var effects=player.getActiveEffects().stream().map(MobEffectInstance::new).toList();
        state.put("effects",MobEffectInstance.CODEC.listOf().encodeStart(player.registryAccess().createSerializationContext(NbtOps.INSTANCE),effects).getOrThrow());
        var motion=player.getDeltaMovement();state.putDouble("motion_x",motion.x);state.putDouble("motion_y",motion.y);state.putDouble("motion_z",motion.z);
        return new ChessReturn(player.level().dimension(),player.position(),player.getYRot(),player.getXRot(),state);
    }
    CompoundTag encode(){
        var tag=new CompoundTag();tag.putString("dimension",level.identifier().toString());
        tag.putDouble("x",at.x);tag.putDouble("y",at.y);tag.putDouble("z",at.z);tag.putFloat("yaw",yaw);tag.putFloat("pitch",pitch);tag.put("state",state.copy());return tag;
    }
    static ChessReturn decode(CompoundTag tag){
        var dimension=ResourceKey.create(Registries.DIMENSION,Identifier.parse(tag.getStringOr("dimension","minecraft:overworld")));
        return new ChessReturn(dimension,new Vec3(tag.getDoubleOr("x",0),tag.getDoubleOr("y",64),tag.getDoubleOr("z",0)),
                tag.getFloatOr("yaw",0),tag.getFloatOr("pitch",0),tag.getCompoundOrEmpty("state"));
    }
    void hold(ServerPlayer player){
        player.getAbilities().invulnerable=true;player.getAbilities().mayfly=false;player.getAbilities().flying=false;
        player.setRemainingFireTicks(0);player.fallDistance=0;
        if(!Chessroom.world(player.level())){
            if(!player.getActiveEffects().isEmpty())player.removeAllEffects();
        }else{
            ChessReach.hold(player);
            for(var effect:java.util.List.copyOf(player.getActiveEffects()))
                if(!effect.is(net.minecraft.world.effect.MobEffects.NIGHT_VISION))player.removeEffect(effect.getEffect());
            var sight=player.getEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
            if(sight==null||!sight.isInfiniteDuration())player.addEffect(new MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.NIGHT_VISION,-1,0,false,false,false));
        }
        player.setHealth(Math.min(player.getMaxHealth(),state.getFloatOr("health",player.getHealth())));
        player.getFoodData().setFoodLevel(state.getIntOr("food",20));player.getFoodData().setSaturation(state.getFloatOr("saturation",5));
        var food=state.getCompoundOrEmpty("food_data").copy();food.putInt("foodTickTimer",0);
        player.getFoodData().readAdditionalSaveData(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,player.registryAccess(),food));
    }
    void restore(ServerPlayer player){
        var target=player.level().getServer().getLevel(level);
        if(target==null)throw new IllegalStateException("Chess return dimension disappeared: "+level.identifier());
        player.closeContainer();player.stopUsingItem();player.removeAllEffects();
        player.setGameMode(GameType.byName(state.getStringOr("mode","survival")));
        ChessReach.restore(player,state);
        if(!player.teleportTo(target,at.x,at.y,at.z,Set.of(),yaw,pitch,true))throw new IllegalStateException("Chess return teleport rejected");
        player.setNoGravity(state.getBooleanOr("no_gravity",false));
        player.getAbilities().invulnerable=state.getBooleanOr("invulnerable",false);
        player.getAbilities().mayfly=state.getBooleanOr("mayfly",false);player.getAbilities().flying=state.getBooleanOr("flying",false);
        player.onUpdateAbilities();player.setRemainingFireTicks(state.getIntOr("fire",0));player.fallDistance=state.getDoubleOr("fall_distance",0);
        // The ordinary-world authority loop retires its transient active tag in Chessroom.
        // Restore the entry state only after leaving the room, before adjudicating its loss.
        if(state.getBooleanOr("greed_active",false)&&player.entityTags().contains("sin_greed"))player.entityTags().add("sin_greed_active");
        player.getFoodData().setFoodLevel(state.getIntOr("food",20));player.getFoodData().setSaturation(state.getFloatOr("saturation",5));
        player.getFoodData().readAdditionalSaveData(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,player.registryAccess(),state.getCompoundOrEmpty("food_data")));
        if(state.get("effects")!=null){
            var effects=MobEffectInstance.CODEC.listOf().parse(player.registryAccess().createSerializationContext(NbtOps.INSTANCE),state.get("effects")).getOrThrow();
            for(var effect:effects){
                if(effect.is(net.minecraft.world.effect.MobEffects.SATURATION)&&state.getBooleanOr("cunny_saturation",false)
                        &&!me.skywars2.SkyWars2.game().items().cunny().vitality().saturationActive(player))continue;
                player.addEffect(new MobEffectInstance(effect));
            }
        }
        // Health Boost must restore the maximum before restoring health above the ordinary cap.
        player.setHealth(Math.min(player.getMaxHealth(),state.getFloatOr("health",player.getHealth())));
        // Reapplying Absorption otherwise refills the shield that was partially spent on entry.
        player.setAbsorptionAmount(state.getFloatOr("absorption",0));
        player.setDeltaMovement(new Vec3(state.getDoubleOr("motion_x",0),state.getDoubleOr("motion_y",0),state.getDoubleOr("motion_z",0)));
        player.needsSync=true;player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player));
    }
}
