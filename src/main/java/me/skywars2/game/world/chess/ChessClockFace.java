package me.skywars2.game.world.chess;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;

/** Two 19x7 concrete wall panels, with a 17x5 one-block-pixel MM:SS face. */
final class ChessClockFace implements AutoCloseable {
    static final String[] DIGITS={"111101101101111","010110010010111","111001111100111","111001111001111","101101111001001",
            "111100111001111","111100111101111","111001001001001","111101111101111","111101111001111"};
    private final ServerLevel level;private final int room;
    private int white=-1,black=-1;
    ChessClockFace(ServerLevel level,int room){this.level=level;this.room=room;}
    void show(int whiteSeconds,int blackSeconds){
        if(white!=whiteSeconds){draw(ChessPosition.Side.WHITE,whiteSeconds);white=whiteSeconds;}
        if(black!=blackSeconds){draw(ChessPosition.Side.BLACK,blackSeconds);black=blackSeconds;}
    }
    static boolean pixel(int seconds,int column,int row){
        if(column<0||column>=17||row<0||row>=5)return false;
        if(column==8)return row==1||row==3;
        int slot=column<8?column/4:2+(column-10)/4;
        int x=column<8?column%4:(column-10)%4;
        if(column==7||column==9||x<0||x>=3)return false;
        int digit=switch(slot){case 0->seconds/600;case 1->seconds/60%10;case 2->seconds%60/10;default->seconds%10;};
        return DIGITS[digit].charAt(row*3+x)=='1';
    }
    private void draw(ChessPosition.Side side,int seconds){
        seconds=Math.clamp(seconds,0,5999);int time=seconds;
        var background=Blocks.CONCRETE.pick(side==ChessPosition.Side.WHITE?DyeColor.WHITE:DyeColor.BLACK).defaultBlockState();
        var ink=Blocks.CONCRETE.pick(side==ChessPosition.Side.WHITE?DyeColor.BLACK:DyeColor.WHITE).defaultBlockState();
        int ox=ChessBoard.originX(room),oz=ChessBoard.originZ(room),z=oz+(side==ChessPosition.Side.WHITE?0:21);
        ChessroomEdits.run(()->{
            for(int col=-1;col<=17;col++)for(int row=-1;row<=5;row++){
                int x=ox+(side==ChessPosition.Side.WHITE?2+col:18-col);
                var at=new BlockPos(x,9-row,z);var state=pixel(time,col,row)?ink:background;
                if(!level.getBlockState(at).equals(state))level.setBlock(at,state,2|16|32);
            }
        });
    }
    @Override public void close(){
        if(white<0&&black<0)return;
        int ox=ChessBoard.originX(room),oz=ChessBoard.originZ(room);
        ChessroomEdits.run(()->{for(int z:new int[]{oz,oz+21})for(int x=1;x<=19;x++)for(int y=4;y<=10;y++)
            level.setBlock(new BlockPos(ox+x,y,z),Blocks.DYED_TERRACOTTA.pick(DyeColor.GRAY).defaultBlockState(),2|16|32);});
        white=black=-1;
    }
}
