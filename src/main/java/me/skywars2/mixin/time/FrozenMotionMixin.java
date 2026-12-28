package me.skywars2.mixin.time;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import me.skywars2.game.effects.LbcFrozenMotion;

@Mixin(Entity.class)
public abstract class FrozenMotionMixin {
    @ModifyVariable(method="setTicksFrozen",at=@At("HEAD"),argsOnly=true)
    private int skywars2$preventIceBuildup(int ticks){
        if(ticks>0&&(Object)this instanceof net.minecraft.server.level.ServerPlayer player){
            var game=me.skywars2.SkyWars2.game();
            if(game!=null&&game.items().frost().immune(player))return 0;
        }
        return ticks;
    }
    @ModifyVariable(method="setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V",at=@At("HEAD"),argsOnly=true)
    private Vec3 skywars2$lockedVelocity(Vec3 requested){
        return ((Entity)(Object)this).entityTags().contains(LbcFrozenMotion.LOCK)?Vec3.ZERO:requested;
    }
}
