package me.skywars2.game;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.TreeMap;
import me.skywars2.SkyWars2;
import me.skywars2.game.net.metrics.ServerTickMetrics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;

/** Repeated, real ticks followed by a separate wire sample so encoding cannot inflate tick timings. */
final class WinterTrafficChecks {
    private static final int WARMUP = 100, MEASURE = 1000, WIRE = 100;
    private static WinterTrafficChecks active;
    private final ServerPlayer player;
    private final RegenerationBeltChecks.ScheduledClient client;
    private final long[] nanos = new long[MEASURE];
    private int age, acknowledged;
    private long started, elapsed;

    private WinterTrafficChecks(GameController game) {
        player = Objects.requireNonNull(game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha")));
        client = new RegenerationBeltChecks.ScheduledClient(game, player);
    }

    static void start(GameController game) {
        if (active != null) throw new IllegalStateException("winter-traffic is already running");
        active = new WinterTrafficChecks(game);
    }

    static void tick(GameController game) {
        var probe = active;
        if (probe == null) return;
        try {
            if (!probe.sample(game)) return;
            SkyWars2.LOGGER.info("[check] PASS winter-traffic");
        } catch (Throwable failure) {
            SkyWars2.LOGGER.error("[check] FAIL winter-traffic", failure);
        }
        active = null;
        probe.client.close();
    }

    private boolean sample(GameController game) {
        client.acknowledge();
        var outgoing = client.packets();
        while (acknowledged < outgoing.size()) {
            var packet = outgoing.get(acknowledged++);
            if (packet instanceof ClientboundKeepAlivePacket alive)
                client.listener().handleKeepAlive(new ServerboundKeepAlivePacket(alive.getId()));
            if (packet instanceof ClientboundPingPacket ping)
                client.listener().handlePong(new ServerboundPongPacket(ping.getId()));
            if (packet instanceof ClientboundDisconnectPacket drop)
                throw new IllegalStateException("Probe disconnected: " + drop.reason().getString());
        }
        int i = ++age - WARMUP;
        if (i == 0) started = System.nanoTime();
        if (i > 0 && i <= MEASURE) {
            long duration = ServerTickMetrics.completedTickNanos(game.server(), game.server().getTickCount() - 1);
            if (duration < 0) throw new IllegalStateException("Missing completed tick");
            nanos[i - 1] = duration;
            if (i == MEASURE) elapsed = System.nanoTime() - started;
        }
        if (i <= MEASURE) {
            outgoing.clear();
            acknowledged = 0;
        }
        if (i < MEASURE + WIRE) return false;
        if (player.connection != client.listener() || !client.ready()) throw new IllegalStateException("Viewer disconnected");
        var packets = List.copyOf(client.packets());
        var wire = NetworkTransportChecks.encode(player, packets, true, 256, false);
        if (wire.frames() == 0) throw new IllegalStateException("Empty traffic sample");
        // Attribute movement after the timed window, without recording player names or UUIDs.
        var motion = new TreeMap<String, Integer>();
        var scores = new TreeMap<String,Integer>();
        var attributes = new TreeMap<String,Integer>();
        var latest = new java.util.HashMap<String,net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket.AttributeSnapshot>();
        var repeats = new TreeMap<String,Integer>();
        for (var packet : packets) {
            if (packet instanceof net.minecraft.network.protocol.game.ClientboundSetScorePacket score)
                scores.merge(score.objectiveName(),1,Integer::sum);
            if (packet instanceof net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket change) {
                for (var value : change.getValues()) {
                    String name = value.attribute().getRegisteredName();
                    attributes.merge(name,1,Integer::sum);
                    if (value.equals(latest.put(change.getEntityId()+"/"+name,value)))
                        repeats.merge(name,1,Integer::sum);
                }
            }
            if (!(packet instanceof ClientboundSetEntityMotionPacket update)) continue;
            var entity = player.level().getEntity(update.id());
            String type = entity == null ? "untracked" : BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
            if (entity instanceof net.minecraft.world.entity.item.ItemEntity item)
                type += "." + BuiltInRegistries.ITEM.getKey(item.getItem().getItem());
            if (update.movement().lengthSqr() == 0) type += ".stopped";
            motion.merge(type, 1, Integer::sum);
        }
        if (!motion.isEmpty()) SkyWars2.LOGGER.info("[winter-motion] packets={}", motion);
        SkyWars2.LOGGER.info("[winter-state] scores={} attributes={} repeated={}", scores,attributes,repeats);
        Arrays.sort(nanos);
        SkyWars2.LOGGER.info(String.format(Locale.ROOT,
                "[winter] stage=%s ticks=%d tps=%.3f mean=%.3f p50=%.3f p95=%.3f p99=%.3f max=%.3f wireTicks=%d packets=%d bytes=%d counts=%s sizes=%s",
                SkyWars2.game(player).stage(), MEASURE, MEASURE * 1e9 / elapsed, Arrays.stream(nanos).average().orElseThrow() / 1e6,
                nanos[MEASURE / 2 - 1] / 1e6, nanos[MEASURE * 95 / 100 - 1] / 1e6,
                nanos[MEASURE * 99 / 100 - 1] / 1e6, nanos[MEASURE - 1] / 1e6, WIRE,
                wire.frames(), wire.bytes().length, wire.packetsByType(), wire.bytesByType()));
        return true;
    }
}
