package me.skywars2.mixin.vanity;

import me.skywars2.game.match.checkpoints.MatchRewindScope;
import net.minecraft.world.TickRateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TickRateManager.class)
public abstract class MatchFreezeMixin {
    @Inject(method = "isFrozen", at = @At("HEAD"), cancellable = true)
    private void skywars2$matchCheckpoint(CallbackInfoReturnable<Boolean> result) {
        if (MatchRewindScope.frozen((TickRateManager)(Object)this)) result.setReturnValue(true);
    }
}
