package me.skywars2.mixin.visuals;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import java.util.List;
import me.skywars2.game.effects.SignedEffectVisuals;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import me.skywars2.game.GameController;

/** Covers command, portal and native dimension transfers without a second visual timer. */
@Mixin(ServerPlayer.class)
public abstract class DimensionPostEffectsMixin {
    // Vanilla passes the player's live list to the packet. Netty can still be
    // encoding it when another effect changes on the very same server tick.
    @ModifyArg(method="sendPostEffects",at=@At(value="INVOKE",
            target="Lnet/minecraft/network/protocol/common/ClientboundPostEffectsPacket;<init>(Ljava/util/List;)V"),
            index=0,require=1)
    private List<Identifier> skywars2$snapshotPostEffects(List<Identifier> effects){
        return List.copyOf(effects);
    }

    @WrapMethod(method="setServerLevel")
    private void skywars2$worldProjection(ServerLevel destination,Operation<Void> original){
        var player=(ServerPlayer)(Object)this;
        var from=player.level();
        original.call(destination);
        var game=me.skywars2.SkyWars2.game();
        if(game!=null&&game.items()!=null)game.items().hedgehogDimensions().changedWorld(player,from,player.level());
        if(player.connection!=null){
            me.skywars2.game.presentation.projectiles.WeaponSpreadVisuals.forget(player);
            SignedEffectVisuals.synchronize(player);
        }
    }
}
