package me.skywars2.game.world.chess;

import java.util.function.LongSupplier;
import me.skywars2.game.GameController;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;

/** Test-only access to the monotonic source and actual concrete clock face. */
public final class ChessClockTestAccess {
    private ChessClockTestAccess() {}
    public static Chessroom service(GameController game,LongSupplier now){return new Chessroom(game,now);}
    public static void verify(ServerLevel level,int room){
        var clock=new ChessClock();long now=1;
        clock.update(now,ChessPosition.Side.WHITE,false);now+=3_600_000_000_000L;
        clock.update(now,ChessPosition.Side.WHITE,false);require(clock.seconds(ChessPosition.Side.WHITE)==600&&clock.expired()==null,"first White move is untimed");
        clock.moved(now);now+=30_000_000_000L;clock.update(now,ChessPosition.Side.BLACK,true);
        require(clock.seconds(ChessPosition.Side.BLACK)==600,"jump animation does not use either player's time");
        clock.update(now,ChessPosition.Side.BLACK,false);now+=61_500_000_000L;clock.update(now,ChessPosition.Side.BLACK,false);
        require(clock.seconds(ChessPosition.Side.BLACK)==539&&clock.seconds(ChessPosition.Side.WHITE)==600,"only active side charged with upward display rounding");
        clock.moved(now);clock.update(now,ChessPosition.Side.WHITE,false);now+=30_000_000_000L;clock.update(now,ChessPosition.Side.WHITE,false);
        require(clock.seconds(ChessPosition.Side.WHITE)==570&&clock.seconds(ChessPosition.Side.BLACK)==539,"independent ten-minute budgets");
        try(var face=new ChessClockFace(level,room)){
            face.show(600,600);int ox=ChessBoard.originX(room),oz=ChessBoard.originZ(room);
            for(var side:ChessPosition.Side.values()){
                int ink=0,z=oz+(side==ChessPosition.Side.WHITE?0:21);
                var foreground=Blocks.CONCRETE.pick(side==ChessPosition.Side.WHITE?DyeColor.BLACK:DyeColor.WHITE);
                var background=Blocks.CONCRETE.pick(side==ChessPosition.Side.WHITE?DyeColor.WHITE:DyeColor.BLACK);
                for(int x=1;x<=19;x++)for(int y=4;y<=10;y++){
                    var state=level.getBlockState(new BlockPos(ox+x,y,z));
                    require(state.is(foreground)||state.is(background),"clock uses only the requested concrete pair");if(state.is(foreground))ink++;
                }
                require(ink==46,"10:00 has exactly 46 foreground pixel blocks on each panel");
                int oneX=ox+(side==ChessPosition.Side.WHITE?3:17);
                require(level.getBlockState(new BlockPos(oneX,9,z)).is(foreground),"digit orientation reads correctly from inside both walls");
                require(level.getBlockState(new BlockPos(ox+10,8,z)).is(foreground)
                        &&level.getBlockState(new BlockPos(ox+10,7,z)).is(background),"one-block colon has separated dots");
            }
            face.show(599,0);
            require(level.getBlockState(new BlockPos(ox+2,9,oz)).is(Blocks.CONCRETE.pick(DyeColor.BLACK)),"10:00 changes to09:59");
        }
        require(level.getBlockState(new BlockPos(ChessBoard.originX(room)+10,8,ChessBoard.originZ(room))).is(Blocks.DYED_TERRACOTTA.pick(DyeColor.GRAY)),"released panel restores original wall");
        now+=600_000_000_000L;clock.update(now,ChessPosition.Side.WHITE,false);
        require(clock.seconds(ChessPosition.Side.WHITE)==0&&clock.expired()==ChessPosition.Side.WHITE,"zero budget expires exactly once without catch-up loops");
    }
    private static void require(boolean passed,String why){if(!passed)throw new IllegalStateException("Chess clock: "+why);}
}
