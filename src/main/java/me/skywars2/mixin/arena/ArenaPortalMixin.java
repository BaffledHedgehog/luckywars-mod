package me.skywars2.mixin.arena;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.skywars2.game.match.rooms.RoomHost;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EndPortalBlock;
import net.minecraft.world.level.block.NetherPortalBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({NetherPortalBlock.class, EndPortalBlock.class})
public abstract class ArenaPortalMixin {
    // Select the correct world before vanilla searches for, or builds, the return portal.
    @WrapOperation(method = "getPortalDestination", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/MinecraftServer;getLevel(Lnet/minecraft/resources/ResourceKey;)Lnet/minecraft/server/level/ServerLevel;"))
    private ServerLevel skywars2$home(MinecraftServer server, ResourceKey<Level> key, Operation<ServerLevel> original,
                                       ServerLevel from, Entity actor, BlockPos entrance) {
        var home = RoomHost.portalReturn(from, actor);
        return home == null ? original.call(server,key) : home;
    }
}
