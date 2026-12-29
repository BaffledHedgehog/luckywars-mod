package me.skywars2.game.gui;

import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import java.util.Map;
import java.util.WeakHashMap;

/** Private UI cues. Never broadcast these through the world sound engine. */
final class NewDropAudio {
    private static final Identifier OPEN=Identifier.parse("skywars2:ui.new_drop.open");
    private static final Identifier LOSS=Identifier.parse("skywars2:ui.new_drop.loss");
    private static final Identifier TICK=Identifier.parse("skywars2:ui.new_drop.spin_tick");
    private static final Identifier WIN=Identifier.parse("skywars2:ui.new_drop.win");
    private record Playing(String token,Identifier event) {}
    private static final Map<ServerPlayer,Playing> PLAYING=new WeakHashMap<>();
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
    static void win(ServerPlayer player) {play(player,WIN,.75f);}
    static void result(ServerPlayer player,boolean success,int count) {
        play(player,success?WIN:LOSS,.75f/(float)Math.sqrt(count));
    }
    static void spin(ServerPlayer player,NewDropUpgrader.Pending pending) {
        var current=PLAYING.get(player);
        if(current!=null&&current.token().equals(pending.token()))return;
        // A batch shares the five-second track. Never restart it for late
        // stops, including after a pause or a restored session.
        if(pending.phase()>=NewDropRoulette.TICKS)return;
        pause(player);stop(player,OPEN);
        // Native sound packets have no seek field. Stream a pre-trimmed remaining
        // tail on resume, without replaying the beginning or loading every variant.
        int track=pending.version()==1?1:2;
        var id=Identifier.parse("skywars2:ui.new_drop.spin."+track+"_"+pending.phase());
        PLAYING.put(player,new Playing(pending.token(),id));play(player,id,.21f);
    }
    static void pause(ServerPlayer player) {
        var current=PLAYING.remove(player);
        if(current!=null)stop(player,current.event());
        stop(player,TICK); // Also silence a legacy viewer during pack migration.
    }
    static void stopMoving(ServerPlayer player) {stop(player,OPEN);pause(player);}
    static void stopAll(ServerPlayer player) {stopMoving(player);stop(player,LOSS);stop(player,WIN);}
}
