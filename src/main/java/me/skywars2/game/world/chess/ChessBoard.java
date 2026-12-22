package me.skywars2.game.world.chess;

import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Geometry and visuals belong to one board, independently of other concurrent parties. */
final class ChessBoard implements AutoCloseable {
    static final String PIECE="skywars2.chess.piece", SQUARE="skywars2.chess.square.";
    private final ServerLevel level;
    final int room;
    private final Map<Integer,Actor> actors=new HashMap<>();
    private final Set<Integer> highlights=new LinkedHashSet<>();
    private int selected=-1,checked=-1,selectionTicks;
    private PieceDisplay selectionArrow;
    ChessBoard(ServerLevel level,int room){this.level=level;this.room=room;}
    static int originX(int room){return room%1024*ChessroomGenerator.PERIOD;}
    static int originZ(int room){return room/1024*ChessroomGenerator.PERIOD;}
    Vec3 square(int square){return new Vec3(originX(room)+4+(square&7)*2,1,originZ(room)+4+(square>>3)*2);}
    Vec3 entry(ChessPosition.Side side){return new Vec3(originX(room)+11,1,originZ(room)+(side==ChessPosition.Side.WHITE?1.5:20.5));}
    int square(BlockPos position){
        int x=position.getX()-originX(room)-3,z=position.getZ()-originZ(room)-3;
        return position.getY()==0&&x>=0&&x<16&&z>=0&&z<16?(z/2)*8+x/2:-1;
    }
    boolean contains(Vec3 at){return at.x>originX(room)&&at.x<originX(room)+21&&at.z>originZ(room)&&at.z<originZ(room)+21&&at.y>=1&&at.y<15;}
    int square(Entity entity){for(var entry:actors.entrySet())if(entry.getValue().interaction==entity)return entry.getKey();return -1;}
    List<Entity> entities(){var result=new ArrayList<Entity>();for(var actor:actors.values()){result.add(actor.display);result.add(actor.interaction);}return List.copyOf(result);}
    Set<Integer> highlights(){return Set.copyOf(highlights);}
    boolean animating(){return actors.values().stream().anyMatch(actor->actor.flightFrom!=null);}
    List<Vec3> tick(){
        var landings=new ArrayList<Vec3>();
        for(var actor:actors.values())if(actor.tick())landings.add(actor.display.position());
        if(selectionArrow!=null){
            var actor=actors.get(selected);
            if(actor!=null)selectionArrow.setPos(actor.display.position().add(0,ChessMoveAnimation.height(actor.piece.type())+.4
                    +.12*(1-Math.cos(++selectionTicks*Math.PI/20)),0));
        }
        return landings;
    }
    void start(ChessPosition position){
        clear();ChessroomEdits.run(()->{
            for(int x=3;x<19;x++)for(int z=3;z<19;z++){
                var at=new BlockPos(originX(room)+x,0,originZ(room)+z);
                level.setBlock(at,ChessroomGenerator.floor(at.getX(),at.getZ()),2|16|32);
            }
        });
        for(int square=0;square<64;square++)if(position.piece(square)!=null)actors.put(square,new Actor(square,position.piece(square)));
        updateCheck(position);
    }
    void highlight(int selected,ChessPosition position){
        restoreHighlights();if(selected<0)return;
        this.selected=selected;selectionTicks=0;
        var actor=actors.get(selected);
        if(actor!=null){
            actor.display.setGlowingTag(true);actor.display.setGlowColorOverride(0xFFD52A);
            selectionArrow=new PieceDisplay(level);
            var stack=new ItemStack(Items.PAPER);stack.set(DataComponents.ITEM_MODEL,Identifier.parse("skywars2:chess/selection_arrow"));
            selectionArrow.setItemStack(stack);selectionArrow.setItemTransform(ItemDisplayContext.NONE);
            selectionArrow.setBillboardConstraints(Display.BillboardConstraints.CENTER);
            selectionArrow.setBrightnessOverride(new Brightness(15,15));selectionArrow.setShadowRadius(0);
            selectionArrow.setPosRotInterpolationDuration(1);selectionArrow.setNoGravity(true);
            selectionArrow.entityTags().add("skywars2.chess.selection");
            selectionArrow.setPos(actor.display.position().add(0,ChessMoveAnimation.height(actor.piece.type())+.4,0));
            if(!level.addFreshEntity(selectionArrow)){selectionArrow.discard();selectionArrow=null;}
        }
        for(var move:position.legalMoves())if(move.from()==selected)highlights.add(move.to());
        ChessroomEdits.run(()->{
            paint(selected,selected==checked?net.minecraft.world.item.DyeColor.RED:net.minecraft.world.item.DyeColor.YELLOW);
            for(var square:highlights){var center=square(square);boolean capture=position.piece(square)!=null;
                for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++)
                    level.setBlock(BlockPos.containing(center.x+x,0,center.z+z),
                            (capture?Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.RED):Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.LIME)).defaultBlockState(),2|16|32);
            }
        });
    }
    void restoreHighlights(){
        if(selectionArrow!=null){selectionArrow.discard();selectionArrow=null;}
        var actor=actors.get(selected);if(actor!=null){actor.display.setGlowingTag(false);actor.display.setGlowColorOverride(-1);}
        ChessroomEdits.run(()->{
            if(selected>=0)paint(selected,selected==checked?net.minecraft.world.item.DyeColor.RED:null);
            for(var square:highlights){var center=square(square);
                for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++){
                    var at=BlockPos.containing(center.x+x,0,center.z+z);
                    level.setBlock(at,square==checked?Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.RED).defaultBlockState():ChessroomGenerator.floor(at.getX(),at.getZ()),2|16|32);
                }
            }
        });highlights.clear();selected=-1;
    }
    private void paint(int square,net.minecraft.world.item.DyeColor color){
        var center=square(square);
        for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++){
            var at=BlockPos.containing(center.x+x,0,center.z+z);
            level.setBlock(at,color==null?ChessroomGenerator.floor(at.getX(),at.getZ()):Blocks.DYED_TERRACOTTA.pick(color).defaultBlockState(),2|16|32);
        }
    }
    private void updateCheck(ChessPosition position){
        int next=-1;
        if(position.inCheck())for(int s=0;s<64;s++){
            var piece=position.piece(s);
            if(piece!=null&&piece.side()==position.sideToMove()&&piece.type()==ChessPosition.PieceType.KING){next=s;break;}
        }
        if(next==checked)return;
        int old=checked;checked=next;
        ChessroomEdits.run(()->{if(old>=0)paint(old,null);if(checked>=0)paint(checked,net.minecraft.world.item.DyeColor.RED);});
    }
    void move(ChessPosition before,ChessPosition.Move move,ChessPosition after){
        restoreHighlights();var mover=actors.remove(move.from());
        if(mover==null)throw new IllegalStateException("Missing chess moving actor");
        var victim=actors.remove(move.to());if(victim!=null)victim.close();
        if(mover.piece.type()==ChessPosition.PieceType.PAWN&&(move.from()&7)!=(move.to()&7)&&before.piece(move.to())==null){
            var passant=actors.remove((move.from()&~7)|(move.to()&7));if(passant!=null)passant.close();
        }
        if(mover.piece.type()==ChessPosition.PieceType.KING&&Math.abs(move.to()-move.from())==2){
            int rookFrom=(move.from()&~7)+(move.to()>move.from()?7:0),rookTo=(move.from()+move.to())/2;
            var rook=actors.remove(rookFrom);if(rook==null)throw new IllegalStateException("Missing castling rook");
            rook.moveTo(rookTo,after.piece(rookTo));actors.put(rookTo,rook);
        }
        mover.moveTo(move.to(),after.piece(move.to()));actors.put(move.to(),mover);
        updateCheck(after);
        for(int square=0;square<64;square++){
            var actor=actors.get(square);
            if(!java.util.Objects.equals(after.piece(square),actor==null?null:actor.piece))throw new IllegalStateException("Chess position/visual mismatch");
        }
    }
    private void clear(){restoreHighlights();if(checked>=0){int old=checked;checked=-1;ChessroomEdits.run(()->paint(old,null));}for(var actor:actors.values())actor.close();actors.clear();}
    @Override public void close(){clear();}
    private static final class PieceDisplay extends Display.ItemDisplay {
        PieceDisplay(ServerLevel level){super(EntityTypes.ITEM_DISPLAY,level);}
        @Override public boolean shouldBeSaved(){return false;}
    }
    private static final class PieceInteraction extends Interaction {
        PieceInteraction(ServerLevel level){super(EntityTypes.INTERACTION,level);}
        @Override public boolean shouldBeSaved(){return false;}
    }
    private final class Actor implements AutoCloseable {
        final PieceDisplay display=new PieceDisplay(level);
        final PieceInteraction interaction=new PieceInteraction(level);
        ChessPosition.Piece piece;int at=-1;
        Vec3 flightFrom,flightTo;int flightTicks;
        Actor(int square,ChessPosition.Piece piece){
            display.setItemTransform(ItemDisplayContext.FIXED);display.setNoGravity(true);
            display.setTransformation(new Transformation(new Vector3f(),new Quaternionf(),new Vector3f(1.25f),new Quaternionf()));
            display.setBrightnessOverride(new Brightness(15,15));display.setShadowRadius(0);display.setShadowStrength(0);
            display.setViewRange(2);display.setPosRotInterpolationDuration(1);display.setWidth(2);display.setHeight(3);
            display.entityTags().add(PIECE);interaction.entityTags().add(PIECE);interaction.setWidth(1.25f);interaction.setResponse(false);
            moveTo(square,piece);
            if(!level.addFreshEntity(display)||!level.addFreshEntity(interaction)){close();throw new IllegalStateException("Cannot publish chess piece");}
        }
        void moveTo(int square,ChessPosition.Piece value){
            boolean animate=at>=0;
            if(at>=0){display.entityTags().remove(SQUARE+at);interaction.entityTags().remove(SQUARE+at);}
            at=square;piece=java.util.Objects.requireNonNull(value);
            var stack=new ItemStack(Items.PAPER);stack.set(DataComponents.ITEM_MODEL,Identifier.parse("skywars2:chess/"+
                    piece.side().name().toLowerCase(java.util.Locale.ROOT)+"_"+piece.type().name().toLowerCase(java.util.Locale.ROOT)));
            display.setItemStack(stack);
            // 26.3 adds RY(pi) inside ItemDisplayRenderer; compensate it for +Z-facing white knights.
            display.setYRot(piece.side()==ChessPosition.Side.WHITE?180:0);display.setXRot(0);
            var point=square(square);
            if(animate){flightFrom=display.position();flightTo=point;flightTicks=0;}
            else{display.setPos(point);interaction.setPos(point);}
            interaction.setHeight(ChessMoveAnimation.height(piece.type()));
            display.entityTags().add(SQUARE+at);interaction.entityTags().add(SQUARE+at);
        }
        boolean tick(){
            if(flightFrom==null)return false;
            flightTicks++;
            var point=flightFrom.lerp(flightTo,ChessMoveAnimation.progress(flightTicks))
                    .add(0,ChessMoveAnimation.lift(piece.type(),flightTicks),0);
            display.setPos(point);interaction.setPos(point);
            if(flightTicks<ChessMoveAnimation.LANDING_TICKS)return false;
            flightFrom=null;flightTo=null;return true;
        }
        @Override public void close(){display.discard();interaction.discard();}
    }
}
