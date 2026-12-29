package me.skywars2.media.client.serverpacks;

import net.minecraft.client.resources.server.DownloadedPackSource;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.repository.PackSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(DownloadedPackSource.class)
abstract class DownloadedPackSourceMixin {
    @Shadow private PackSource packType;

    // This source also serves local-world packs. Only multiplayer downloads are movable.
    @ModifyArg(method = "loadRequestedPacks", index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/packs/repository/Pack;<init>("
                    + "Lnet/minecraft/server/packs/PackLocationInfo;"
                    + "Lnet/minecraft/server/packs/repository/Pack$ResourcesSupplier;"
                    + "Lnet/minecraft/server/packs/repository/Pack$Metadata;"
                    + "Lnet/minecraft/server/packs/PackSelectionConfig;)V"))
    private PackSelectionConfig skywars2$movableServerPack(PackSelectionConfig selection) {
        if (packType != PackSource.SERVER) return selection;
        return new PackSelectionConfig(selection.required(), selection.defaultPosition(), false);
    }
}
