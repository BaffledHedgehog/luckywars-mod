package me.skywars2.game.gui;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.util.ArrayList;
import java.util.Arrays;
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
    private static final BlockState ICING=Blocks.DYED_TERRACOTTA.pick(DyeColor.BROWN).defaultBlockState();
    private static final int LIFT=7, GIANT_RX=100, GIANT_RY=46, GIANT_RZ=80;
    private static final int GIANT_SHELL_TICKS=6*20;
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
    private final LevelChunk[] cache=new LevelChunk[WIDTH*WIDTH];
    private final boolean[] lookedUp=new boolean[WIDTH*WIDTH];
    private Page history,tail;
    private final java.util.BitSet pending=new java.util.BitSet();
    private int floor,scatterSeed,scatterDirections,minFlightSq=Integer.MAX_VALUE,maxFlightSq;
    private Gather giant;
    private int scan,rotation,smallCount,moved,giantMoved,scattered,peakMoves;
    private int age,peakQueue,peakHistory,firstLocal,firstGiant,firstScatter,finishedShell,outerSize,outerMoved;
    private int minLift=Integer.MAX_VALUE,largeLift,localMoves,giantTicks;
    private long giantNanos;
    private long worstTickNanos;
    private boolean scattering,stopped;

    GingerbreadCompression(GameController game,ServerPlayer owner){
        this.game=game;
        level=game.maps().level();
        epoch=game.items().epoch();
        random=RandomSource.create(owner.getRandom().nextLong());
        // Only pure geometry runs on the worker. All 16 small loaves share one offset table.
        shapes=game.maps().computeFromSnapshot(()->List.of(
                new Shape(5,3,4),new Shape(10,5,8),new Shape(GIANT_RX,GIANT_RY,GIANT_RZ)));
    }

    int smallCount(){return smallCount;}
    int moved(){return moved;}
    int giantMoved(){return giantMoved;}
    int scattered(){return scattered;}
    int peakMoves(){return peakMoves;}
    long worstTickNanos(){return worstTickNanos;}
    GingerbreadVictory.CompressionStats stats(){
        return new GingerbreadVictory.CompressionStats(GIANT_RX*2,minLift,largeLift,localMoves,
                firstLocal,firstGiant,firstScatter,finishedShell,outerSize,outerMoved,
                peakQueue,peakHistory,giantTicks,giantNanos,minFlightSq,maxFlightSq,scatterDirections);
    }

    void small(){
        // Bounded rejection sampling. Keep the two manors and the central roof unobstructed.
        for(int i=0;i<512&&smallCount<16&&!terrain.isEmpty();i++){
            int key=terrain.getInt(random.nextInt(terrain.size()));
            int x=((FIRST+key%WIDTH)<<4)+random.nextInt(16);
            int z=((FIRST+key/WIDTH)<<4)+random.nextInt(16);
            if(Math.max(Math.abs(x),Math.abs(z))>LIMIT-9||x*x+z*z<32*32)continue;
            var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
            if(chunk==null)continue;
            int y=surface(chunk,x,z);
            if(y<level.getMinY()||y+LIFT+3>level.getMaxY())continue;
            boolean clear=true;
            for(var job:local){
                int dx=x-job.center.getX(),dz=z-job.center.getZ();
                if(dx*dx+dz*dz<20*20){clear=false;break;}
            }
            if(clear){
                var middle=new BlockPos(x,y+LIFT,z);
                minLift=Math.min(minLift,middle.getY()-y);
                local.add(new Gather(middle,0,9,64));
                smallCount++;
            }
        }
    }

    void large(){local.add(new Gather(center(LIFT,5),1,18,512));}

    void giant(){
        local.clear();
        giant=new Gather(center(GIANT_RY+1,GIANT_RY),2,0,512);
        floor=giant.center.getY()-GIANT_RY;
    }

    void scatter(){
        scatterSeed=random.nextInt();
        scattering=true;
        giant=null;
    }

    void stop(){
        stopped=true;
        shapes.cancel(false);
        local.clear();
        giant=null;
        history=tail=null;
        pending.clear();
    }

    // Repeated getChunkNow calls dominate a sparse surface scan. Cache misses as well as hits
    // for this tick only. No chunk is pinned across ticks or loaded to complete the effect.
    private LevelChunk resident(int x,int z){
        int key=((z>>4)-FIRST)*WIDTH+(x>>4)-FIRST;
        if(!lookedUp[key]){
            lookedUp[key]=true;
            cache[key]=level.getChunkSource().getChunkNow(x>>4,z>>4);
        }
        return cache[key];
    }
    private int surface(LevelChunk chunk,int x,int z){
        return chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15);
    }

    private BlockPos center(int dy,int halfHeight){
        int y=level.getMinY()-1;
        for(int radius=0;radius<=12&&y<level.getMinY();radius++)
            for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                if(Math.max(Math.abs(x),Math.abs(z))!=radius)continue;
                var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
                if(chunk!=null)y=Math.max(y,surface(chunk,x,z));
            }
        if(y<level.getMinY())y=(int)game.maps().look().y;
        var result=new BlockPos(0,Math.clamp(y+dy,level.getMinY()+halfHeight,level.getMaxY()-halfHeight),0);
        if(dy==LIFT)largeLift=result.getY()-y;
        return result;
    }

    void tick(){
        if(stopped)return;
        if(game.stage()!=GameController.Stage.ENDING||!game.items().currentEpoch(epoch)
                ||game.maps().busy()||game.maps().level()!=level){stop();return;}
        age++;
        long start=System.nanoTime();
        int before=moved+scattered;
        // Discover only already resident terrain. Never keep a chunk reference or force a load.
        for(int i=0;i<32&&giant==null&&!scattering;i++){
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
        if(scattering){
            // Drain the shell first. Bound both elapsed work and block changes per packet burst.
            var arena=LbcBedwarsArena.at(level);
            for(int n=0;n<2048&&history!=null&&System.nanoTime()-start<12_000_000L;n++){
                scatterBlock(history,history.cursor++,arena);
                if(history.cursor==history.size)history=history.next;
            }
            if(history==null)tail=null;
            if(scattered>0&&firstScatter==0)firstScatter=age;
        }else if(giant!=null){
            var shape=plans.get(2);
            giant.advance(shape,start+(giant.target<shape.shell.length?12_000_000L:9_000_000L));
            if(giantMoved>0&&firstGiant==0)firstGiant=age;
            outerSize=shape.shell.length;
            if(giant.target>=outerSize&&giant.vacant==null&&finishedShell==0)finishedShell=age;
            giantTicks++;
            giantNanos+=System.nanoTime()-start;
        }else{
            long deadline=start+5_000_000L;
            for(int i=0;i<local.size()&&System.nanoTime()<deadline;i++){
                var job=local.get((rotation+i)%local.size());
                job.advance(plans.get(job.index),deadline);
            }
            rotation++;
            localMoves=moved;
            if(moved>0&&firstLocal==0)firstLocal=age;
        }
        Arrays.fill(cache,null);
        Arrays.fill(lookedUp,false);
        peakMoves=Math.max(peakMoves,moved+scattered-before);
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

    // Only the visible pastry is scattered. Containers were baked into inert icing.
    // The map journal owns the original terrain and its block entities at lobby reset.
    private static final class Page {
        static final int CAPACITY=1024;
        Page next;
        final long[] positions=new long[CAPACITY];
        final BlockState[] visible=new BlockState[CAPACITY];
        int size,cursor;
    }

    private int cell(BlockPos pos){
        int x=pos.getX()+GIANT_RX,z=pos.getZ()+GIANT_RZ,y=pos.getY()-floor;
        if(x<0||x>=2*GIANT_RX||z<0||z>=2*GIANT_RZ||y<0||y>=2*GIANT_RY)return -1;
        return (y*2*GIANT_RZ+z)*2*GIANT_RX+x;
    }

    private void remember(BlockPos pos,BlockState visible){
        if(tail==null)history=tail=new Page();
        if(tail.size==Page.CAPACITY){
            tail.next=new Page();
            tail=tail.next;
        }
        int i=tail.size++;
        tail.positions[i]=pos.asLong();
        tail.visible[i]=visible;
        pending.set(cell(pos));
        peakHistory=++giantMoved;
    }

    private static BlockState appearance(BlockState state){
        return state.hasBlockEntity()||!state.getFluidState().isEmpty()||!state.isSolidRender()?ICING:state;
    }

    private void scatterBlock(Page page,int index,LbcBedwarsArena arena){
        var from=BlockPos.of(page.positions[index]);
        pending.clear(cell(from));
        var chunk=resident(from.getX(),from.getZ());
        var state=page.visible[index];
        if(chunk==null||chunk.getBlockState(from)!=state||arena!=null&&!arena.allowsRemoval(level,from))return;
        // The first vector often misses the 20-block sphere. Share retries within
        // a 4x4x4 fragment as well, so one miss doesn't scatter its cells across
        // unrelated client meshes. Keep two independent tries for trapped blocks.
        int seed=scatterSeed^(from.getX()>>2)*73856093^(from.getY()>>2)*19349663^(from.getZ()>>2)*83492791;
        var dest=new BlockPos.MutableBlockPos();
        for(int attempt=0;attempt<12;attempt++){
            int bits=attempt<10?it.unimi.dsi.fastutil.HashCommon.mix(seed+attempt*0x7f4a7c15):random.nextInt();
            int dx=(bits&1023)*41/1024-20,dy=((bits>>>10)&1023)*41/1024-20,dz=((bits>>>20)&1023)*41/1024-20;
            int distance=dx*dx+dy*dy+dz*dz;
            if(distance<1||distance>400)continue;
            dest.set(from.getX()+dx,from.getY()+dy,from.getZ()+dz);
            if(level.isOutsideBuildHeight(dest))continue;
            int target=cell(dest);
            if(target>=0&&pending.get(target))continue;
            var destination=resident(dest.getX(),dest.getZ());
            if(destination==null||!destination.getBlockState(dest).isAir()||occupied(dest)
                    ||arena!=null&&!arena.allowsType(level,dest,state))continue;
            if(!level.setBlock(from,AIR,FLAGS))return;
            if(!level.setBlock(dest.immutable(),state,FLAGS)){
                level.setBlock(from,state,FLAGS);
                return;
            }
            minFlightSq=Math.min(minFlightSq,distance);
            maxFlightSq=Math.max(maxFlightSq,distance);
            scatterDirections|=1<<((dx<0?1:0)|(dy<0?2:0)|(dz<0?4:0));
            scattered++;
            return;
        }
    }

    private final class Gather {
        final BlockPos center;
        final int index,radius,limit,seed=random.nextInt(256);
        final LongArrayFIFOQueue deeper=new LongArrayFIFOQueue();
        final BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();
        int column,target,core,nextY,top;
        BlockPos vacant;
        BlockState picked;
        boolean done,onShell;
        Gather(BlockPos center,int index,int radius,int limit){
            this.center=center;this.index=index;this.radius=radius;this.limit=limit;
        }

        // Fill the exact external skin first. After that, consume the rest in vertical runs.
        BlockPos next(Shape shape){
            onShell=target<shape.shell.length;
            int packed,y;
            if(onShell){
                packed=shape.shell[target++];
                y=(byte)(packed>>8);
            }else{
                if(nextY>=top){
                    if(core>=shape.cores.length)return null;
                    top=(shape.cores[core++]>>8)&255;
                    nextY=-top;
                }
                packed=shape.cores[core-1];
                y=nextY++;
            }
            return center.offset((byte)packed,y,(byte)(packed>>16));
        }

        void advance(Shape shape,long deadline){
            if(done)return;
            var arena=LbcBedwarsArena.at(level);
            // Pace the visible surface itself, including skipped or occupied cells.
            // Never catch up with a burst after a slow tick. Interior work can use
            // the remaining time before the scatter cue, under the same deadline.
            int shellEnd=index==2&&target<shape.shell.length
                    ?target+Math.ceilDiv(shape.shell.length,GIANT_SHELL_TICKS):Integer.MAX_VALUE;
            int remaining=limit;
            for(int work=0;work<limit*16&&remaining>0&&System.nanoTime()<deadline;work++){
                if(vacant==null){
                    if(target>=shellEnd)return;
                    var pos=next(shape);
                    if(pos==null){done=true;return;}
                    var chunk=resident(pos.getX(),pos.getZ());
                    if(chunk==null||!chunk.getBlockState(pos).isAir()||occupied(pos))continue;
                    vacant=pos;
                }else if(work==0){
                    var destination=resident(vacant.getX(),vacant.getZ());
                    if(destination==null||!destination.getBlockState(vacant).isAir()||occupied(vacant)){
                        vacant=null;
                        continue;
                    }
                }
                var from=source(shape);
                if(from==null){
                    if(done)return;
                    continue;
                }
                var visible=appearance(picked);
                if(arena!=null){
                    if(!arena.allowsType(level,vacant,visible)){vacant=null;continue;}
                    if(!arena.allowsRemoval(level,from))continue;
                }
                var snapshot=picked.hasBlockEntity()?game.maps().snapshot(level,from):null;
                if(!level.setBlock(from,AIR,FLAGS))continue;
                if(!level.setBlock(vacant,visible,FLAGS)){
                    game.maps().restoreSnapshot(level,from,snapshot!=null?snapshot:new MapManager.BlockSnapshot(picked,null),FLAGS);
                    vacant=null;
                    continue;
                }
                if(index==2){
                    remember(vacant,visible);
                    if(onShell)outerMoved++;
                }
                vacant=null;
                moved++;
                remaining--;
            }
        }

        // Drain one resident chunk at a time, keeping the surface-first passes within it.
        // Collection and dispersal then dirty a small set of client meshes together.
        BlockPos source(Shape shape){
            int x,z,y;
            int width=radius*2;
            int columns=index==2?terrain.size()*256:width*width;
            if(column<columns&&(index!=2||(column&255)!=0||deeper.isEmpty())){
                if(index==2){
                    int key=terrain.getInt(column>>>8);
                    int cell=(seed+73*(column&255)+key)&255;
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
                if(deeper.isEmpty()){done=true;return null;}
                long next=deeper.dequeueLong();
                x=BlockPos.getX(next);z=BlockPos.getZ(next);y=BlockPos.getY(next);
            }
            if(Math.abs(x)>LIMIT||Math.abs(z)>LIMIT)return null;
            var chunk=resident(x,z);
            if(chunk==null)return null;
            int bottom=index==2?level.getMinY():Math.max(level.getMinY(),center.getY()-radius*2);
            y=Math.min(y,surface(chunk,x,z));
            if(index!=2)y=Math.min(y,center.getY()+radius);
            if(y<bottom)return null;
            int half=shape.height(x-center.getX(),z-center.getZ());
            int low=center.getY()-half,high=center.getY()+half;
            for(int n=0;n<16&&y>=bottom;n++,y--){
                // A just-placed loaf can be 92 blocks tall. Jump straight beneath
                // the entire reserved span instead of rescanning our own writes.
                if(y>=low&&y<high){y=low;continue;}
                if(chunk.getSection(chunk.getSectionIndex(y)).hasOnlyAir()){y&=~15;continue;}
                cursor.set(x,y,z);
                picked=chunk.getBlockState(cursor);
                if(picked.isAir())continue;
                if(y>bottom)enqueue(x,y-1,z);
                return cursor.immutable();
            }
            if(y>=bottom)enqueue(x,y,z);
            return null;
        }
        void enqueue(int x,int y,int z){
            deeper.enqueue(BlockPos.asLong(x,y,z));
            peakQueue=Math.max(peakQueue,deeper.size());
        }
    }

    /** Only the six-neighbour boundary and the height of each column need storage.
     * The giant has 1.54 million voxels but just 60,192 exterior cells. */
    private static final class Shape {
        final int rx,rz;
        final byte[] heights;
        final int[] shell,cores;
        Shape(int rx,int ry,int rz){
            this.rx=rx;this.rz=rz;
            int area=4*rx*rz;
            heights=new byte[area];
            for(int z=-rz;z<rz;z++)for(int x=-rx;x<rx;x++){
                double a=(x+.5)/rx,b=(z+.5)/rz;
                int half=(int)(ry*Math.sqrt(Math.max(0,1-a*a-b*b))+.5);
                heights[(z+rz)*2*rx+x+rx]=(byte)half;
            }
            var boundary=new IntArrayList(2*area);
            var interior=new IntArrayList(area);
            // The giant is centred at (0,0). Align even the partial edge patches
            // to chunk boundaries, keeping the shuffled order and complete shell.
            int step=rx==GIANT_RX?16:8;
            int left=step==16?(-rx&~15):-rx,back=step==16?(-rz&~15):-rz;
            int width=(rx-left+step-1)/step,depth=(rz-back+step-1)/step;
            for(int i=0;i<width*depth;i++){
                int tile=(i*131)%(width*depth);
                int x0=tile%width*step+left,z0=tile/width*step+back;
                for(int z=Math.max(-rz,z0);z<Math.min(z0+step,rz);z++)
                    for(int x=Math.max(-rx,x0);x<Math.min(x0+step,rx);x++){
                    int h=height(x,z);
                    if(h==0)continue;
                    int inner=Math.min(h-1,Math.min(Math.min(height(x-1,z),height(x+1,z)),
                            Math.min(height(x,z-1),height(x,z+1))));
                    int packed=(x&255)|((z&255)<<16);
                    for(int y=h-1;y>=inner;y--){
                        boundary.add(packed|(y<<8));
                        boundary.add(packed|((-y-1&255)<<8));
                    }
                    if(inner>0)interior.add(packed|(inner<<8));
                }
            }
            shell=boundary.toIntArray();
            cores=interior.toIntArray();
        }
        int height(int x,int z){
            if(x< -rx||x>=rx||z< -rz||z>=rz)return 0;
            return heights[(z+rz)*2*rx+x+rx];
        }
    }
}
