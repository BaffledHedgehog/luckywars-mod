package me.skywars2.game.gui;

import me.skywars2.game.GameController;
import me.skywars2.game.players.NewYearDrops;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** One victory timeline per arena. The audio clock runs on the client even during slow ticks. */
public final class SeasonalVictory {
    private static final Identifier SPIRAL=Identifier.parse("skywars2:win.spiral");
    private static final Identifier GOLEM=Identifier.parse("minecraft:lbcsounds.ponos");
    private final GameController game;
    private final SpiralCompression spiral;
    private final GolemVictory fountain;
    private Identifier track;
    private int age;
    private long started, revealed;

    public SeasonalVictory(GameController game) {
        this.game=game;
        spiral=new SpiralCompression(game);
        fountain=new GolemVictory(game);
    }

    public boolean start(ServerPlayer winner,int effect) {
        if(game.stage()!=GameController.Stage.ENDING || game.member(winner.getUUID())!=winner || track!=null)return false;
        if(effect==NewYearDrops.SPIRAL_ID) {
            spiral.start();
            track=SPIRAL;
        } else if(effect==NewYearDrops.GOLEM_ID) {
            fountain.start();
            track=GOLEM;
            play();
        } else return false;
        return true;
    }

    private void play() {
        var sound=Holder.direct(SoundEvent.createVariableRangeEvent(track));
        for(var viewer:game.roster()) {
            viewer.connection.send(new ClientboundSoundEntityPacket(sound,SoundSource.MASTER,viewer,1,1,0));
        }
        started=System.nanoTime();
    }

    /** Return the remaining ending timer. Keep the final image for two seconds after publication. */
    public int tick(int remaining) {
        if(track==null)return remaining;
        age++;
        if(track==GOLEM) {
            fountain.tick();
            return Math.max(1,GolemVictory.TICKS-age+1);
        }
        spiral.tick();
        if(started==0) {
            // Wait before starting the recording, never block the game thread on the computation.
            if(!spiral.ready() && age<100)return 77;
            play();
        }
        long now=System.nanoTime();
        // 1 s lead-in, then the transient at 0.96 s minus 0.16 s of original head silence.
        if(revealed==0 && now-started>=1_800_000_000L) {
            spiral.reveal();
            revealed=System.nanoTime();
        }
        if(revealed==0)return 41;
        return (int)Math.max(1,41-(now-revealed)/50_000_000L);
    }

    public void leave(ServerPlayer viewer) {
        if(track!=null && started!=0)viewer.connection.send(new ClientboundStopSoundPacket(track,SoundSource.MASTER));
    }

    public void stop() {
        if(track==null)return;
        for(var viewer:game.roster())leave(viewer);
        if(track==SPIRAL)spiral.stop();
        else fountain.stop();
        track=null;
        age=0;
        started=revealed=0;
    }
}
