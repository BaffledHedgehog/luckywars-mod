package me.skywars2.mixin.projectiles;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.skywars2.SkyWars2;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Keep vanilla zero-damage acceptance, cooldown, knockback and criterion delivery.
 * Genie still modifies native power after the ordinary Blaze special case is removed. */
@Mixin(Snowball.class)
public abstract class SnowballImpactMixin {
    @ModifyConstant(method="onHitEntity",constant=@Constant(intValue=3))
    private int skywars2$ordinarySnowballNoHealthDamage(int blazeDamage){return 0;}

    @WrapOperation(method="onHitEntity",at=@At(value="INVOKE",target=
            "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)V"))
    private void skywars2$cannonImpact(Entity target,DamageSource source,float amount,Operation<Void> nativeHurt){
        var game=SkyWars2.game();
        if(game!=null&&game.items().shooters().cannonImpact((Snowball)(Object)this,target))return;
        nativeHurt.call(target,source,amount);
    }
}
