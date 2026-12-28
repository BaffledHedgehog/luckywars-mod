package me.skywars2.game.gui;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import me.skywars2.game.GameController;
import me.skywars2.game.modes.bedwars.LbcBedwarsArena;
import me.skywars2.game.modes.bedwars.LbcBedwarsRoleGuards;
import me.skywars2.game.world.maps.MapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** Surface-first gathering for the three sizes of gingerbread in one victory. */
final class GingerbreadCompression {
    private static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_SKIP_ALL_SIDEEFFECTS;
    private static final BlockState AIR=Blocks.AIR.defaultBlockState();
    private static final int LIMIT=MapManager.OUTER_ARENA_LIMIT;
    private static final int FIRST=(-LIMIT)>>4, WIDTH=(LIMIT>>4)-FIRST+1;
    private final GameController game;
    private final ServerLevel level;
    private final String epoch;
    private final RandomSource random;
    private final CompletableFuture<List<Shape>> shapes;
    private final IntArrayList terrain=new IntArrayList();
    private final boolean[] discovered=new boolean[WIDTH*WIDTH];
    private final List<Gather> local=new ArrayList<>();
    private final ArrayDeque<Move> history=new ArrayDeque<>();
    private Gather giant;
    private int scan,rotation,smallCount,moved,giantMoved,restored,peakMoves;
    private long worstTickNanos;
    private boolean reversing,stopped;

    GingerbreadCompression(GameController game,ServerPlayer owner){
        this.game=game;
        level=game.maps().level();
        epoch=game.items().epoch();
        random=RandomSource.create(owner.getRandom().nextLong());
        // Only pure geometry runs on the worker. All 16 small loaves share one offset table.
        shapes=game.maps().computeFromSnapshot(()->List.of(
                new Shape(5,3,4),new Shape(10,5,8),new Shape(50,23,40)));
    }

    int smallCount(){return smallCount;}
    int moved(){return moved;}
    int giantMoved(){return giantMoved;}
    int restored(){return restored;}
    int peakMoves(){return peakMoves;}
    long worstTickNanos(){return worstTickNanos;}

    void small(){
        // Bounded rejection sampling. Keep the two manors and the central roof unobstructed.
        for(int i=0;i<512&&smallCount<16&&!terrain.isEmpty();i++){
            int key=terrain.getInt(random.nextInt(terrain.size()));
            int x=((FIRST+key%WIDTH)<<4)+random.nextInt(16);
            int z=((FIRST+key/WIDTH)<<4)+random.nextInt(16);
            if(Math.max(Math.abs(x),Math.abs(z))>LIMIT-9||x*x+z*z<32*32)continue;
            var chunk=resident(x,z);
            if(chunk==null)continue;
            int y=surface(chunk,x,z);
            if(y<level.getMinY()||y+6>=level.getMaxY())continue;
            boolean clear=true;
            for(var job:local){
                int dx=x-job.center.getX(),dz=z-job.center.getZ();
                if(dx*dx+dz*dz<20*20){clear=false;break;}
            }
            if(clear){
                local.add(new Gather(new BlockPos(x,y+4,z),0,9,10));
                smallCount++;
            }
        }
    }

    void large(){local.add(new Gather(center(-10,5),1,18,40));}

    void giant(){
        local.clear();
        giant=new Gather(center(24,23),2,0,640);
    }

    void reverse(){
        reversing=true;
        giant=null;
    }

    void stop(){
        stopped=true;
        shapes.cancel(false);
        local.clear();
        giant=null;
        history.clear();
    }

    private LevelChunk resident(int x,int z){return level.getChunkSource().getChunkNow(x>>4,z>>4);}
    private int surface(LevelChunk chunk,int x,int z){
        return chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15);
    }

    private BlockPos center(int dy,int halfHeight){
        int y=level.getMinY()-1;
        for(int radius=0;radius<=12&&y<level.getMinY();radius++)
            for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                if(Math.max(Math.abs(x),Math.abs(z))!=radius)continue;
                var chunk=resident(x,z);
                if(chunk!=null)y=Math.max(y,surface(chunk,x,z));
            }
        if(y<level.getMinY())y=(int)game.maps().look().y;
        return new BlockPos(0,Math.clamp(y+dy,level.getMinY()+halfHeight,level.getMaxY()-halfHeight),0);
    }

    void tick(){
        if(stopped)return;
        if(game.stage()!=GameController.Stage.ENDING||!game.items().currentEpoch(epoch)
                ||game.maps().busy()||game.maps().level()!=level){stop();return;}
        long start=System.nanoTime();
        int before=moved+restored;
        // Discover only already resident terrain. Never keep a chunk reference or force a load.
        for(int i=0;i<32&&giant==null&&!reversing;i++){
            int key=(scan++*131)%(WIDTH*WIDTH);
            if(discovered[key])continue;
            var chunk=level.getChunkSource().getChunkNow(FIRST+key%WIDTH,FIRST+key/WIDTH);
            if(chunk!=null&&MapManager.hasTerrain(chunk)){
                terrain.add(key);
                discovered[key]=true;
            }
        }
        var plans=shapes.getNow(null);
        if(plans==null||!LbcBedwarsRoleGuards.publication(level))return;
        if(reversing){
            for(int n=0;n<1600&&!history.isEmpty()&&System.nanoTime()-start<7_000_000L;n++)
                undo(history.removeLast());
        }else if(giant!=null){
            giant.advance(plans.get(2),start+3_000_000L);
        }else{
            long deadline=start+2_500_000L;
            for(int i=0;i<local.size()&&System.nanoTime()<deadline;i++){
                var job=local.get((rotation+i)%local.size());
                job.advance(plans.get(job.index),deadline);
            }
            rotation++;
        }
        peakMoves=Math.max(peakMoves,moved+restored-before);
        worstTickNanos=Math.max(worstTickNanos,System.nanoTime()-start);
    }

    // Keep room for the falling pastries and the camera even if a viewer flies into the loaf.
    private boolean occupied(BlockPos pos){
        for(var viewer:level.players()){
            double dy=pos.getY()-viewer.getY();
            if(dy < -2||dy > 8)continue;
            double dx=pos.getX()+.5-viewer.getX(),dz=pos.getZ()+.5-viewer.getZ();
            if(dx*dx+dz*dz<36)return true;
        }
        return false;
    }

    // The reverse cue is a visual rewind. Never overwrite later pillars, cottages or player edits.
    // The normal map journal owns the remaining cells on skip, disconnect and lobby transition.
    private record Move(BlockPos from,BlockPos to,BlockState visible,MapManager.BlockSnapshot original){}
    private void undo(Move move){
        var from=resident(move.from.getX(),move.from.getZ());
        var to=resident(move.to.getX(),move.to.getZ());
        if(from==null||to==null||!from.getBlockState(move.from).isAir()
                ||to.getBlockState(move.to)!=move.visible)return;
        var arena=LbcBedwarsArena.at(level);
        if(arena!=null&&!arena.allowsType(level,move.from,move.original.state()))return;
        if(!level.setBlock(move.to,AIR,FLAGS))return;
        game.maps().restoreSnapshot(level,move.from,move.original,FLAGS);
        restored++;
    }

    private final class Gather {
        final BlockPos center;
        final int index,radius,limit,seed=random.nextInt(256);
        final LongArrayFIFOQueue deeper=new LongArrayFIFOQueue();
        int column,target;
        BlockPos vacant;
        Gather(BlockPos center,int index,int radius,int limit){
            this.center=center;this.index=index;this.radius=radius;this.limit=limit;
        }

        void advance(Shape shape,long deadline){
            if(target>=shape.offsets.size()&&vacant==null)return;
            var arena=LbcBedwarsArena.at(level);
            int remaining=limit;
            for(int work=0;work<limit*16&&remaining>0&&System.nanoTime()<deadline;work++){
                if(vacant==null){
                    if(target>=shape.offsets.size())return;
                    int packed=shape.offsets.getInt(target++);
                    var pos=center.offset((byte)packed,(byte)(packed>>8),(byte)(packed>>16));
                    var chunk=resident(pos.getX(),pos.getZ());
                    if(chunk==null||!chunk.getBlockState(pos).isAir())continue;
                    vacant=pos;
                }
                var from=source(shape);
                if(from==null)continue;
                var source=resident(from.getX(),from.getZ());
                var destination=resident(vacant.getX(),vacant.getZ());
                if(destination==null||!destination.getBlockState(vacant).isAir()||occupied(vacant)){vacant=null;continue;}
                var state=source.getBlockState(from);
                // Never instantiate a second active container, portal or flowing source in the sky.
                var visible=state.hasBlockEntity()||!state.getFluidState().isEmpty()||!state.isSolidRender()
                        ?Blocks.DYED_TERRACOTTA.pick(DyeColor.BROWN).defaultBlockState():state;
                if(arena!=null&&(!arena.allowsRemoval(level,from)||!arena.allowsType(level,vacant,visible)))continue;
                var snapshot=state.hasBlockEntity()?game.maps().snapshot(level,from):new MapManager.BlockSnapshot(state,null);
                if(!level.setBlock(from,AIR,FLAGS))continue;
                if(!level.setBlock(vacant,visible,FLAGS)){
                    game.maps().restoreSnapshot(level,from,snapshot,FLAGS);
                    vacant=null;
                    continue;
                }
                if(index==2){
                    history.addLast(new Move(from,vacant,visible,snapshot));
                    giantMoved++;
                }
                vacant=null;
                moved++;
                remaining--;
            }
        }

        // First pass visits the tops of all columns, striped across the map. A queued column
        // then descends one solid block per pass so a tall tower cannot monopolise the effect.
        BlockPos source(Shape shape){
            int x,z,y;
            int width=radius*2;
            int columns=index==2?terrain.size()*256:width*width;
            if(column<columns){
                if(index==2){
                    int key=terrain.getInt(column%terrain.size());
                    int cell=(seed+73*(column/terrain.size())+key)&255;
                    x=((FIRST+key%WIDTH)<<4)+(cell&15);
                    z=((FIRST+key/WIDTH)<<4)+(cell>>4);
                }else{
                    int cell=(seed+73*column)%columns;
                    x=center.getX()+cell%width-radius;
                    z=center.getZ()+cell/width-radius;
                }
                column++;
                y=level.getMaxY()-1;
            }else{
                if(deeper.isEmpty())return null;
                var next=BlockPos.of(deeper.dequeueLong());
                x=next.getX();z=next.getZ();y=next.getY();
            }
            if(Math.abs(x)>LIMIT||Math.abs(z)>LIMIT)return null;
            var chunk=resident(x,z);
            if(chunk==null)return null;
            int bottom=index==2?level.getMinY():Math.max(level.getMinY(),center.getY()-radius*2);
            y=Math.min(y,surface(chunk,x,z));
            if(index!=2)y=Math.min(y,center.getY()+radius);
            var pos=new BlockPos.MutableBlockPos();
            for(int n=0;n<16&&y>=bottom;n++,y--){
                if(chunk.getSection(chunk.getSectionIndex(y)).hasOnlyAir()){y&=~15;continue;}
                if(shape.inside(x-center.getX(),y-center.getY(),z-center.getZ()))continue;
                pos.set(x,y,z);
                if(chunk.getBlockState(pos).isAir())continue;
                if(y>bottom)deeper.enqueue(BlockPos.asLong(x,y-1,z));
                return pos.immutable();
            }
            if(y>=bottom)deeper.enqueue(BlockPos.asLong(x,y,z));
            return null;
        }
    }

    /** Voxel-centred ellipsoid, shuffled within each shell to grow all sides together. */
    private static final class Shape {
        final int rx,ry,rz;
        final IntArrayList offsets=new IntArrayList();
        Shape(int rx,int ry,int rz){
            this.rx=rx;this.ry=ry;this.rz=rz;
            var layers=new IntArrayList[ry+1];
            for(int i=0;i<layers.length;i++)layers[i]=new IntArrayList();
            int size=8*rx*ry*rz;
            // Coprime to all three volumes, so the permutation visits every cell once.
            for(int i=0,p=0;i<size;i++,p=(p+36511)%size){
                int x=p%(2*rx)-rx,y=p/(2*rx)%(2*ry)-ry,z=p/(4*rx*ry)-rz;
                if(!inside(x,y,z))continue;
                int layer=(int)(ry*(1-Math.sqrt(distance(x,y,z))));
                layers[layer].add((x&255)|((y&255)<<8)|((z&255)<<16));
            }
            for(var layer:layers)offsets.addAll(layer);
        }
        private double distance(int x,int y,int z){
            double a=(x+.5)/rx,b=(y+.5)/ry,c=(z+.5)/rz;
            return a*a+b*b+c*c;
        }
        boolean inside(int x,int y,int z){return distance(x,y,z)<=1;}
    }
}
