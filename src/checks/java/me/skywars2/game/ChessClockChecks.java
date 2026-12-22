package me.skywars2.game;

import java.util.concurrent.atomic.AtomicLong;
import me.skywars2.SkyWars2;
import me.skywars2.game.match.checkpoints.MatchPlayerCheckpoint;
import me.skywars2.game.world.chess.ChessClockTestAccess;
import me.skywars2.game.world.chess.ChessPosition;
import me.skywars2.game.world.chess.Chessroom;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Real room, monotonic clocks, concrete pixels and attributed timeout death. */
public final class ChessClockChecks {
    private static Scene running;
    private ChessClockChecks() {}
    public static void run(GameController game){require(running==null,"exclusive fixture");var scene=new Scene(game);running=scene;
        try{scene.start();}catch(RuntimeException|Error e){running=null;scene.close();throw e;}}
    public static void tick(GameController game){var scene=running;if(scene==null)return;
        try{if(!scene.step())return;running=null;scene.close();SkyWars2.LOGGER.info("[check] PASS chess-clock (real-time budgets, untimed first White turn, paused jumps, native mirrored concrete faces, attributed timeout and cleanup)");}
        catch(Throwable e){running=null;scene.close();SkyWars2.LOGGER.error("[check] FAIL chess-clock",e);}}
    private static final class Scene implements AutoCloseable {
        final GameController game;final WoolBucketChecks.Fixture base;final AtomicLong now=new AtomicLong(1);
        final Chessroom service;final ServerPlayer white,black;final MatchPlayerCheckpoint ws,bs;
        Vec3 wh,bh;int stage,started,room,lives,kills;boolean closed;
        Scene(GameController game){this.game=game;base=new WoolBucketChecks.Fixture(game,false);white=base.owner;black=base.other;
            ws=new MatchPlayerCheckpoint(game,white);bs=new MatchPlayerCheckpoint(game,black);service=ChessClockTestAccess.service(game,now::get);}
        void start(){base.prepareParticipants();base.move(black,white.position().add(4,0,0));wh=white.position();bh=black.position();
            if(game.lives(black.getUUID())<2)game.addRuneLives(black,1);lives=game.lives(black.getUUID());kills=game.players().get(white.getUUID()).kills;
            require(service.begin(white),"real duel admitted");started=game.server().getTickCount();}
        boolean step(){require(game.server().getTickCount()-started<180,"bounded room preparation");service.tick();var view=service.view(white);
            if(stage==0){if(view==null||!view.phase().equals("ACTIVE"))return false;
                room=view.room();now.addAndGet(3_600_000_000_000L);service.tick();require(service.view(white)!=null,"one real hour before White's first move does not expire clock");
                require(service.clickSquare(white,ChessPosition.parseSquare("e2"))&&service.clickSquare(white,ChessPosition.parseSquare("e4")),"first White move starts actual animation");stage=1;return false;}
            if(view!=null&&view.animating())return false;
            now.addAndGet(599_000_000_000L);service.tick();require(service.view(white)!=null&&black.isAlive(),"Black still has one second left");
            now.addAndGet(2_000_000_000L);service.tick();
            require(service.activeCount()==0&&white.level()==base.level&&black.level()==base.level
                    &&white.position().distanceToSqr(wh)<1e-6&&black.position().distanceToSqr(bh)<1e-6,"timeout releases and returns both original positions");
            require(white.isAlive()&&black.isDeadOrDying()&&game.lives(black.getUUID())==lives-1
                    &&game.players().get(white.getUUID()).kills==kills+1,"timeout kills only the loser and credits winner once");
            ChessClockTestAccess.verify(game.server().getLevel(Chessroom.LEVEL),room);return true;}
        @Override public void close(){if(closed)return;closed=true;boolean wd=white.isDeadOrDying(),bd=black.isDeadOrDying();
            try{service.close();}finally{try{base.close();}finally{
                var ticks=game.server().tickRateManager();boolean frozen=ticks.isFrozen();ticks.setFrozen(true);
                try{if(wd)white.setHealth(0);ws.restoreFrozen();if(bd)black.setHealth(0);bs.restoreFrozen();}finally{ticks.setFrozen(frozen);}}}}
    }
    private static void require(boolean passed,String why){if(!passed)throw new IllegalStateException("Chess clock integration: "+why);}
}
