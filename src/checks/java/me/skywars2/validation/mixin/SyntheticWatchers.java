package me.skywars2.validation.mixin;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Test-only connections are replaced without a native player disconnect. */
@Mixin(ChunkMap.class)
public interface SyntheticWatchers {
    @Accessor("entityMap") Int2ObjectMap<?> skywars2$tracked();

    @Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
    interface Tracker {
        @Invoker("removePlayer") void skywars2$remove(ServerPlayer player);
    }
}
