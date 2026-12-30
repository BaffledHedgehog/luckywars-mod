package me.skywars2.game.match.rooms;

import com.mojang.serialization.MapCodec;
import me.skywars2.SkyWars2;
import me.skywars2.game.core.config.GameConfig;
import me.skywars2.game.world.maps.MapManager;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditionType;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;

/** Scan the void play area once per server boot, before putting its map on top.
 * The rolling window bounds both queued work and the number of retained tickets.
 */
final class ArenaWarmup {
    private static final TicketType TICKET = new TicketType(TicketType.NO_TIMEOUT,
            TicketType.FLAG_LOADING | TicketType.FLAG_KEEP_DIMENSION_ACTIVE);
    private static final int LOW = -MapManager.OUTER_ARENA_LIMIT >> 4;
    private static final int SIDE = (MapManager.OUTER_ARENA_LIMIT >> 4) - LOW + 1;
    private static final int TOTAL = SIDE * SIDE;
    private record Request(ChunkPos pos, CompletableFuture<?> ready) {}
    private final ServerLevel level;
    private final ArrayDeque<Request> window = new ArrayDeque<>();
    private int requested, nonEmpty;
    private boolean done;

    // Level stems are decoded before SERVER_STARTING. Take the setting once on
    // the bootstrap thread so all five registry entries see the same decision.
    private record ParallelDimensions(boolean enabled) implements ResourceCondition {
        static final ResourceConditionType<ParallelDimensions> TYPE = ResourceConditionType.create(
                Identifier.parse("skywars2:parallel_arenas"),
                MapCodec.unit(new ParallelDimensions(GameConfig.load().parallelArenas)));

        @Override public ResourceConditionType<?> getType() { return TYPE; }
        @Override public boolean test(RegistryOps.RegistryInfoLookup registries) { return enabled; }
    }

    static void register() {
        ResourceConditions.register(ParallelDimensions.TYPE);
        Registry.register(BuiltInRegistries.TICKET_TYPE, Identifier.parse("skywars2:arena_warmup"), TICKET);
    }

    ArenaWarmup(ServerLevel level) { this.level = level; }

    boolean advance() {
        if (done) return true;
        var source = level.getChunkSource();
        while (!window.isEmpty() && window.peek().ready.isDone()) {
            var head = window.remove();
            source.removeTicketWithRadius(TICKET,head.pos,0);
            if (head.ready.join() instanceof ChunkResult<?> result && !result.isSuccess())
                throw new IllegalStateException("Void chunk unavailable " + head.pos);
            if (MapManager.hasTerrain(source.getChunkNow(head.pos.x(),head.pos.z()))) nonEmpty++;
        }
        if (requested == TOTAL && window.isEmpty()) {
            done = true;
            SkyWars2.LOGGER.info("[rooms] Prepared {} chunks in {} with {} non-empty", TOTAL, level.dimension().identifier(), nonEmpty);
            return true;
        }
        // Keep nearby positions in the same 8x8 tile so that neighbour generation is reused.
        for (int i=0; i<12 && requested<TOTAL && window.size()<48; i++) {
            int tile = requested / 64;
            int x = tile % (SIDE / 8) * 8 + (requested & 7);
            int z = tile / (SIDE / 8) * 8 + (requested >> 3 & 7);
            requested++;
            var pos = new ChunkPos(x + LOW, z + LOW);
            window.add(new Request(pos,source.addTicketAndLoadWithRadius(TICKET,pos,0)));
        }
        return false;
    }

    void close() {
        for (var entry : window) level.getChunkSource().removeTicketWithRadius(TICKET,entry.pos,0);
        window.clear();
    }
}
