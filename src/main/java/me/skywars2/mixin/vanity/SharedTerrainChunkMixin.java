package me.skywars2.mixin.vanity;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import me.skywars2.game.match.checkpoints.SharedTerrainJournal;
import me.skywars2.game.world.maps.MapManager.BlockSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Covers both vanilla block placement and direct chunk changes by spells. */
@Mixin(LevelChunk.class)
public abstract class SharedTerrainChunkMixin {
    @Inject(method = "setBlockState", at = @At("HEAD"))
    private void skywars2$beforeSharedWrite(BlockPos pos, BlockState state, int flags,
                                            CallbackInfoReturnable<BlockState> result,
                                            @Share("sharedBefore") LocalRef<BlockSnapshot> old) {
        old.set(SharedTerrainJournal.before((LevelChunk)(Object)this, pos, state));
    }

    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void skywars2$afterSharedWrite(BlockPos pos, BlockState state, int flags,
                                           CallbackInfoReturnable<BlockState> result,
                                           @Share("sharedBefore") LocalRef<BlockSnapshot> old) {
        if (result.getReturnValue() != null && old.get() != null)
            SharedTerrainJournal.after((LevelChunk)(Object)this, pos, old.get());
    }
}
