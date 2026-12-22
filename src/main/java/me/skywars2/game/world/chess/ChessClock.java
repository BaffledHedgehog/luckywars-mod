package me.skywars2.game.world.chess;

/** Monotonic chess time. White's first decision is free; non-interactive jumps are paused. */
final class ChessClock {
    static final long TEN_MINUTES=600_000_000_000L;
    private long white=TEN_MINUTES,black=TEN_MINUTES,last;
    private ChessPosition.Side running;
    private boolean started;
    void update(long now,ChessPosition.Side turn,boolean paused){
        debit(now);last=now;running=started&&!paused?turn:null;
    }
    void moved(long now){debit(now);last=now;started=true;running=null;}
    private void debit(long now){
        long elapsed=Math.max(0,now-last);
        if(running==ChessPosition.Side.WHITE)white=Math.max(0,white-elapsed);
        if(running==ChessPosition.Side.BLACK)black=Math.max(0,black-elapsed);
    }
    int seconds(ChessPosition.Side side){return (int)((remaining(side)+999_999_999L)/1_000_000_000L);}
    long remaining(ChessPosition.Side side){return side==ChessPosition.Side.WHITE?white:black;}
    ChessPosition.Side expired(){return white==0?ChessPosition.Side.WHITE:black==0?ChessPosition.Side.BLACK:null;}
}
