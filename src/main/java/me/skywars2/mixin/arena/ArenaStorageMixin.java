package me.skywars2.mixin.arena;

import me.skywars2.game.match.rooms.ArenaScratch;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.file.Path;

@Mixin(LevelStorageSource.LevelStorageAccess.class)
public abstract class ArenaStorageMixin {
    @Unique private final ArenaScratch skywars2$scratch = new ArenaScratch();

    @Inject(method = "getDimensionPath", at = @At("RETURN"), cancellable = true)
    private void skywars2$directory(ResourceKey<Level> key, CallbackInfoReturnable<Path> result) {
        if (ArenaScratch.temporary(key)) result.setReturnValue(skywars2$scratch.path(result.getReturnValue()));
    }
}
