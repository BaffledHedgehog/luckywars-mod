package me.skywars2.game.world.chess;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;

/** Native board blocks, glow, arrow motion and selection cleanup. Uses a just-released fixture board. */
public final class ChessBoardUiChecks {
    private ChessBoardUiChecks() {}
    public static void run(ServerLevel level,int room){
        try(var board=new ChessBoard(level,room)){
            var position=ChessPosition.fromFen("k3r3/8/8/8/8/8/8/4K3 w - - 0 1");
            board.start(position);color(level,board,"e1",DyeColor.RED);
            board.highlight(ChessPosition.parseSquare("e1"),position);
            color(level,board,"e1",DyeColor.RED);color(level,board,"d1",DyeColor.LIME);
            var arrow=arrow(level);double bottom=arrow.getY();
            board.tick();double first=arrow.getY()-bottom;
            for(int i=1;i<20;i++)board.tick();
            require(Math.abs(arrow.getY()-bottom-.24)<1e-6&&first>0&&first<.01,"cosine bob has eased endpoints and exact amplitude");
            board.restoreHighlights();require(arrow.isRemoved(),"deselect removes arrow");color(level,board,"e1",DyeColor.RED);
            var move=ChessPosition.Move.parseUci("e1d1");var after=position.apply(move);board.move(position,move,after);
            color(level,board,"e1",null);color(level,board,"d1",null);
            board.start(ChessPosition.initial());
            board.highlight(ChessPosition.parseSquare("b1"),ChessPosition.initial());
            color(level,board,"b1",DyeColor.YELLOW);arrow=arrow(level);
            board.highlight(ChessPosition.parseSquare("g1"),ChessPosition.initial());
            require(arrow.isRemoved(),"reselection removes old arrow");color(level,board,"b1",null);color(level,board,"g1",DyeColor.YELLOW);
            var selected=board.entities().stream().filter(e->e.entityTags().contains(ChessBoard.SQUARE+ChessPosition.parseSquare("g1")))
                    .filter(Display.ItemDisplay.class::isInstance).map(Display.ItemDisplay.class::cast).findFirst().orElseThrow();
            require(selected.isCurrentlyGlowing(),"selected figure glows yellow");
            arrow=arrow(level);board.close();require(arrow.isRemoved()&&!selected.isCurrentlyGlowing(),"closing cleans up selected marker and glow");color(level,board,"g1",null);
        }
    }
    private static Display.ItemDisplay arrow(ServerLevel level){
        Display.ItemDisplay result=null;
        for(var e:level.getAllEntities())if(e instanceof Display.ItemDisplay d&&!d.isRemoved()&&d.entityTags().contains("skywars2.chess.selection")){
            require(result==null,"only one arrow for this selection");result=d;
        }
        require(result!=null,"native selection arrow exists");return result;
    }
    private static void color(ServerLevel level,ChessBoard board,String name,DyeColor color){
        var at=board.square(ChessPosition.parseSquare(name));
        for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++){
            var p=BlockPos.containing(at.x+x,0,at.z+z);
            require(level.getBlockState(p).equals(color==null?ChessroomGenerator.floor(p.getX(),p.getZ()):Blocks.DYED_TERRACOTTA.pick(color).defaultBlockState()),"all four floor cells have expected color at "+name);
        }
    }
    private static void require(boolean passed,String why){if(!passed)throw new IllegalStateException("Chess board UI: "+why);}
}
