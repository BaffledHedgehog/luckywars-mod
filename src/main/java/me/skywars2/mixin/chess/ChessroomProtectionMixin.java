package me.skywars2.mixin.chess;

import me.skywars2.game.world.chess.Chessroom;
import me.skywars2.game.world.chess.ChessroomEdits;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Native protections run before a drop debits a slot or an explosion writes the board. */
@Mixin(Level.class)
public abstract class ChessroomProtectionMixin {
    @Inject(method="setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",at=@At("HEAD"),cancellable=true)
    private void skywars2$chessBoard(BlockPos position,BlockState state,int flags,int recursion,CallbackInfoReturnable<Boolean> callback){
        if(Chessroom.world((Level)(Object)this)&&!ChessroomEdits.allowed())callback.setReturnValue(false);
    }
    @Mixin(ServerPlayer.class)
    public abstract static class Drop {
        @Inject(method="drop(Z)V",at=@At("HEAD"),cancellable=true)
        private void skywars2$chessDrop(boolean all,CallbackInfo callback){if(Chessroom.protectedEntity((ServerPlayer)(Object)this))callback.cancel();}
    }
    @Mixin(AbstractContainerMenu.class)
    public abstract static class Inventory {
        @Inject(method="clicked",at=@At("HEAD"),cancellable=true)
        private void skywars2$chessThrow(int slot,int button,ContainerInput input,Player player,CallbackInfo callback){
            if(Chessroom.protectedEntity(player)&&(input==ContainerInput.THROW||slot<0&&input==ContainerInput.PICKUP)){
                player.containerMenu.broadcastFullState();callback.cancel();
            }
        }
    }
}
