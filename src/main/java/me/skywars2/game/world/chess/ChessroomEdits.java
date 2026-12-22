package me.skywars2.game.world.chess;

/** Only this small scope may write selection colors to the otherwise immutable room. */
public final class ChessroomEdits {
    private static final ThreadLocal<Integer> DEPTH=ThreadLocal.withInitial(()->0);
    private ChessroomEdits(){}
    public static boolean allowed(){return DEPTH.get()>0;}
    static void run(Runnable task){int prior=DEPTH.get();DEPTH.set(prior+1);try{task.run();}finally{if(prior==0)DEPTH.remove();else DEPTH.set(prior);}}
}
