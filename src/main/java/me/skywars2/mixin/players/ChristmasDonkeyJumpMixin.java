package me.skywars2.mixin.players;

import me.skywars2.SkyWars2;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Server START_RIDING_JUMP is the authoritative jump input for the ordinary donkey. */
@Mixin(AbstractHorse.class)
public abstract class ChristmasDonkeyJumpMixin {
    @Inject(method="handleStartJump",at=@At("TAIL"))
    private void christmasJump(int scale,CallbackInfo ci){
        var game=SkyWars2.game();
        if(scale>0&&game!=null&&game.items()!=null&&game.items().christmasDonkey()!=null)
            game.items().christmasDonkey().jump((AbstractHorse)(Object)this);
    }
}
