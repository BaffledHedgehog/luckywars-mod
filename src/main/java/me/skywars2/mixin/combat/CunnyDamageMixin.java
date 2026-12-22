package me.skywars2.mixin.combat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import me.skywars2.SkyWars2;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Record/criteria/AFTER_DAMAGE retain the complete native hit; only its final HP write is deferred. */
@Mixin(Player.class)
public abstract class CunnyDamageMixin {
    @WrapOperation(method="actuallyHurt",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;setHealth(F)V"))
    private void skywars2$deferredHp(Player victim,float health,Operation<Void> original,@Local(argsOnly=true) DamageSource source){
        var game=SkyWars2.game();
        if(game!=null&&victim instanceof ServerPlayer player&&health<victim.getHealth()){
            float paid=game.items().cunny().vitality().damage(player,source,victim.getHealth()-health);
            health=Math.max(0,victim.getHealth()-paid);
        }
        original.call(victim,health);
    }
}
