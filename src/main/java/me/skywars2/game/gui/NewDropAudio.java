package me.skywars2.game.gui;

import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** Private UI cues. Never broadcast these through the world sound engine. */
final class NewDropAudio {
    private static final Identifier OPEN=Identifier.parse("skywars2:ui.new_drop.open");
    private static final Identifier LOSS=Identifier.parse("skywars2:ui.new_drop.loss");
    private static final Identifier TICK=Identifier.parse("skywars2:ui.new_drop.spin_tick");
    private NewDropAudio() {}

    private static void play(ServerPlayer player,Identifier id,float volume) {
        // Stereo pack assets remain non-positional; only the authenticated owner
        // receives the packet. A fixed seed leaves gameplay RNG untouched.
        player.connection.send(new ClientboundSoundPacket(Holder.direct(SoundEvent.createVariableRangeEvent(id)),
                SoundSource.MASTER,player.getX(),player.getY(),player.getZ(),volume,1,0));
    }
    private static void stop(ServerPlayer player,Identifier id) {
        player.connection.send(new ClientboundStopSoundPacket(id,SoundSource.MASTER));
    }
    static void opening(ServerPlayer player) {
        stopAll(player);play(player,OPEN,.8f);
    }
    static void loss(ServerPlayer player) {play(player,LOSS,.75f);}
    static void wheel(ServerPlayer player,NewDropRoulette.Frame previous,NewDropRoulette.Frame current) {
        // Twelve pegs per revolution follow the same eased, committed timeline.
        // At most one short transient per tick, with no free-running sound loop.
        if(previous==null || previous.pointer()/30!=current.pointer()/30)play(player,TICK,.45f);
    }
    static void pause(ServerPlayer player) {stop(player,TICK);}
    static void stopMoving(ServerPlayer player) {stop(player,OPEN);pause(player);}
    static void stopAll(ServerPlayer player) {stopMoving(player);stop(player,LOSS);}
}
