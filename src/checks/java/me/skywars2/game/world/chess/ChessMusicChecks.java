package me.skywars2.game.world.chess;

import java.util.ArrayList;
import java.util.concurrent.*;
import me.skywars2.SkyWars2;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.sounds.SoundSource;

/** Native sound packets with a deterministic wall clock, without waiting 101 seconds. */
public final class ChessMusicChecks {
    private ChessMusicChecks() {}
    public static void run() {
        var clock = new Clock();
        var packets = new ArrayList<Packet<?>>();
        try {
            var music = new ChessMusic(clock, packets::add);
            music.start(); music.start();
            require(packets.size() == 1 && clock.calls == 1, "start is idempotent");
            var sound = (ClientboundSoundPacket) packets.getFirst();
            require(sound.getSound().value().location().equals(ChessMusic.SOUND)
                    && sound.getSource() == SoundSource.MASTER && sound.getVolume() == .25f
                    && sound.getPitch() == 1, "quiet original-pitch participant stream");
            require(clock.initial == ChessMusic.LOOP_NANOS && clock.delay == ChessMusic.LOOP_NANOS
                    && clock.unit == TimeUnit.NANOSECONDS, "exact wall-clock duration, fixed delay");
            clock.task.run();
            require(packets.size() == 2, "wall clock repeats independently of game ticks");
            music.close(); music.close();
            var stop = (ClientboundStopSoundPacket) packets.getLast();
            require(packets.size() == 3 && clock.future.isCancelled()
                    && ChessMusic.SOUND.equals(stop.getName()) && stop.getSource() == SoundSource.MASTER,
                    "one selective stop cancels the loop");
            clock.task.run(); music.start();
            require(packets.size() == 3, "late callbacks cannot restart a closed party");
            var unopened = new ChessMusic(clock, packets::add);
            unopened.close(); unopened.start();
            require(packets.size() == 3, "cancelled preparation never starts or stops unrelated audio");
        } finally { clock.shutdownNow(); }
        SkyWars2.LOGGER.info("[check] PASS chess-music (native sound/stop packets, real-time loop, idempotence and late-callback cleanup)");
    }
    private static void require(boolean value, String why) {
        if (!value) throw new IllegalStateException("Chess music: " + why);
    }
    private static final class Clock extends ScheduledThreadPoolExecutor {
        Runnable task; long initial, delay; TimeUnit unit; int calls;
        final Future future = new Future();
        Clock() { super(1); }
        @Override public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, long initial, long delay, TimeUnit unit) {
            this.task = task; this.initial = initial; this.delay = delay; this.unit = unit; calls++;
            return future;
        }
    }
    private static final class Future extends FutureTask<Void> implements ScheduledFuture<Void> {
        Future() { super(() -> null); }
        @Override public long getDelay(TimeUnit unit) { return 0; }
        @Override public int compareTo(Delayed other) { return 0; }
    }
}
