package me.skywars2.game.world.chess;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** One stereo stream per participant; repetition is independent of the game tick. */
final class ChessMusic implements AutoCloseable {
    static final Identifier SOUND = Identifier.parse("skywars2:chess.ambience");
    // Exact duration of the bundled 4,854,857-sample, 48kHz Vorbis stream.
    static final long LOOP_NANOS = 101_142_854_000L;
    static final float VOLUME = .25f;
    private final ScheduledExecutorService clock;
    private final Consumer<Packet<?>> audience;
    private ScheduledFuture<?> repeat;
    private boolean started, closed;

    ChessMusic(ScheduledExecutorService clock, Consumer<Packet<?>> audience) {
        this.clock = clock;
        this.audience = audience;
    }

    synchronized void start() {
        if (started || closed) return;
        started = true;
        emit();
        // Fixed delay never queues a burst of missed playbacks after a long pause.
        repeat = clock.scheduleWithFixedDelay(this::emit, LOOP_NANOS, LOOP_NANOS, TimeUnit.NANOSECONDS);
    }

    private synchronized void emit() {
        if (!started || closed) return;
        // The RP stream is stereo/non-positional with a world-sized attenuation
        // distance. No player/world reads occur on the audio thread, even while
        // the teleport or listener position has not caught up on the client.
        audience.accept(new ClientboundSoundPacket(Holder.direct(SoundEvent.createVariableRangeEvent(SOUND)),
                SoundSource.MASTER, 0, 0, 0, VOLUME, 1, 0));
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        if (repeat != null) repeat.cancel(false);
        // This monitor orders stop after any in-flight repeat. A queued repeat
        // sees closed=true and cannot restart music after leaving the room.
        if (started) audience.accept(new ClientboundStopSoundPacket(SOUND, SoundSource.MASTER));
    }
}
