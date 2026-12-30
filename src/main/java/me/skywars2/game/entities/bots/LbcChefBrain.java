package me.skywars2.game.entities.bots;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import java.util.*;

import me.skywars2.game.LbcItems;
import me.skywars2.game.combat.LbcIndirectKills;

/** Resident-chunk, shape-aware action graph. Only native travel moves the mannequin. */
public final class LbcChefBrain {
    private static final int SLICE=192,GLOBAL_NODES=1536,EDIT_LIMIT=1536,MAX_OPEN=8192;
    private static final int GLOBAL_PROBES=36000,SLICE_PROBES=6000;
    private static long budgetTick=Long.MIN_VALUE;
    private static long deadline;
    private static int budget=GLOBAL_NODES,probes;
    public static void beginTick(long tick){if(tick!=budgetTick){budgetTick=tick;budget=GLOBAL_NODES;probes=0;
        deadline=System.nanoTime()+12_000_000L;}}
    private final net.minecraft.world.entity.LivingEntity chef;
    private final Driver driver;
    private final ServerLevel level;
    private List<ItemStack> tools=List.of(new ItemStack(Items.NETHERITE_PICKAXE),new ItemStack(Items.NETHERITE_AXE),
            new ItemStack(Items.NETHERITE_SHOVEL),new ItemStack(Items.NETHERITE_HOE),new ItemStack(Items.SHEARS),LbcWtf.sword());
    private final Set<BlockPos> placed=new HashSet<>();
    private final ArrayDeque<Step> path=new ArrayDeque<>();
    private final Map<Step,Integer> failedSteps=new HashMap<>();
    private Search search;
    private Step progressStep;
    private double bestProgress;
    private int progressAt;
    private BlockPos goal,mining;
    private Vec3 lastGround;
    private BlockState miningState;
    private LbcIndirectKills.Owner miningCause;
    private float progress;
    private int replan,stuck,nextVoidAttempt=Integer.MIN_VALUE,nextBuild,nextJump;
    private Vec3 previous=Vec3.ZERO;
    private boolean airborneJump,pillarLaunched,escapingBody;
    private Step preparingJump,pillarStep;
    private Vec3 runway,flightAim;
    private boolean placementWaiting;
    private int runwayPhase,pillarSettle,resets,searches,runwayStarted,runwayRetreats;
    private String lastReset="none",lastPlacement="none";

    // Sixteenth-block floor precision preserves slabs, stairs, carpets and snow layers.
    private record Spot(int x,int z,int height){
        double y(){return height/16d;}
        Vec3 point(){return new Vec3(x+.5,y(),z+.5);}
        BlockPos cell(){return BlockPos.containing(x+.5,y()+.02,z+.5);}
    }
    private enum Action{WALK,DROP,JUMP,BRIDGE,MINE,MINE_DOWN,MINE_UP,JUMP_BUILD,PILLAR,RAMP}
    private record Step(Spot from,Spot to,Action action){}
    private record Node(Spot spot,double cost,double estimate,Node parent,Action action){}
    private record FloorKey(int x,int z,int low,int high){}
    private static final class Search{
        final Spot start;
        final BlockPos destination;
        final PriorityQueue<Node> open=new PriorityQueue<>(Comparator.comparingDouble(Node::estimate));
        final Map<Spot,Double> costs=new HashMap<>();
        final Map<FloorKey,List<Spot>> floors=new HashMap<>();
        final Map<Spot,Boolean> clearance=new HashMap<>();
        final Map<Step,Boolean> links=new HashMap<>();
        final Node root;
        Node best;
        int expanded;
        Search(Spot start,BlockPos destination){
            this.start=start;this.destination=destination;
            root=new Node(start,0,heuristic(start,destination),null,Action.WALK);best=root;
            open.add(root);costs.put(start,0d);
        }
    }
    /** Movement geometry/search is shared; each actor owns its real actions and supplies. */
    interface Driver {
        net.minecraft.server.level.ServerPlayer owner();
        LbcItems items();
        Vec3 destination();
        Vec3 lookPoint();
        void halt();
        void steer(Vec3 point,boolean jump,Vec3 facing);
        default void steer(Vec3 point,boolean jump){steer(point,jump,null);}
        boolean equip(ItemStack stack);
        boolean aimAction(Vec3 point);
        void acted(Vec3 point);
        void pillarJump();
        boolean canSprint();
        default int actionSerial(){return 0;}
        default void rescue(Vec3 point){}
        default boolean mayRescue(){return true;}
        default void crouch(boolean value){}
        default boolean prepareJump(Vec3 destination){return true;}
        default boolean hasBlocks(){return true;}
        default boolean mayJumpBuild(){return true;}
        default int maxGapJump(){return 5;}
        default boolean nativeActions(){return false;}
        default List<ItemStack> nativeTools(){return null;}
        default boolean mine(BlockPos point){return false;}
        default void abortMining(){}
        default boolean place(BlockPos point,net.minecraft.world.phys.BlockHitResult hit){return false;}
    }
    LbcChefBrain(LbcWtf.Chef chef){this(chef,new Driver(){
        public net.minecraft.server.level.ServerPlayer owner(){return chef.owner;}
        public LbcItems items(){return chef.service.gameItems();}
        public Vec3 destination(){return chef.target.position();}
        public Vec3 lookPoint(){return chef.target.getEyePosition();}
        public void halt(){chef.halt();}
        public void steer(Vec3 point,boolean jump,Vec3 facing){chef.steer(point,jump,facing);}
        public boolean equip(ItemStack stack){return chef.equip(stack);}
        public boolean aimAction(Vec3 point){return chef.aimAction(point);}
        public void acted(Vec3 point){chef.acted(point);}
        public void pillarJump(){chef.pillarJump();}
        public boolean canSprint(){return chef.survival.canSprint();}
        public void crouch(boolean value){chef.setShiftKeyDown(value);}
        public int actionSerial(){return chef.actionSerial;}
        public void rescue(Vec3 point){chef.rescue(point);}
    });}
    LbcChefBrain(net.minecraft.world.entity.LivingEntity actor,Driver driver){this.chef=actor;this.driver=driver;level=(ServerLevel)actor.level();}
    List<ItemStack> tools(){return tools.stream().map(ItemStack::copy).toList();}
    public int searchCount(){return searches;}
    public int resetCount(){return resets;}
    public String diagnostics(){return "path="+path.size()+" next="+path.peek()+" search="+(search==null?"none":
            "actions expanded="+search.expanded+" open="+search.open.size()+" best="+search.best.spot)
            +" goal="+goal+" stuck="+stuck+" replan="+replan+" takeoff="+runwayPhase+" pillar="+pillarLaunched
            +" mining="+mining+" dig="+progress+" pose="+chef.getPose()+" eye="+chef.getEyePosition()+" yaw="+chef.getYRot()+" pitch="+chef.getXRot()+" head="+chef.getYHeadRot()+" action="+driver.actionSerial()+" probes="+probes+" searches="+searches+" ground="+chef.onGround()+" velocity="+chef.getDeltaMovement()+" resets="+resets+" lastReset="+lastReset+" placement="+lastPlacement;}
    Set<BlockPos> checkpointPlaced(){return Set.copyOf(placed);}
    /** Search/mining/run-up caches are disposable; no block, packet, pose or equipment action runs here. */
    void resetForCheckpoint(){
        path.clear();search=null;progressStep=null;failedSteps.clear();goal=null;mining=null;miningState=null;miningCause=null;progress=0;
        bestProgress=0;progressAt=0;replan=0;stuck=0;nextVoidAttempt=Integer.MIN_VALUE;nextBuild=0;nextJump=0;
        previous=chef.position();lastGround=null;escapingBody=false;placementWaiting=false;clearTakeoff();
        resets=0;searches=0;lastReset="checkpoint";lastPlacement="none";
    }
    void restoreCheckpointResources(List<ItemStack> palette,Set<BlockPos> owned){
        tools=palette.stream().map(ItemStack::copy).toList();placed.clear();placed.addAll(owned);resetForCheckpoint();
    }
    public void reset(){reset("external");}
    private void reset(String why){lastReset=why+" step="+path.peek()+" at="+chef.position();resets++;
        path.clear();search=null;progressStep=null;clearMining();placementWaiting=false;replan=0;stuck=0;clearTakeoff();}
    private void clearTakeoff(){airborneJump=false;preparingJump=null;runway=null;flightAim=null;runwayPhase=0;runwayRetreats=0;
        pillarStep=null;pillarLaunched=false;pillarSettle=0;}
    private boolean loaded(BlockPos p){return level.isInWorldBounds(p)&&level.hasChunkAt(p)&&level.getWorldBorder().isWithinBounds(p);}
    private static boolean hazardous(BlockState s){
        var block=s.getBlock();
        if(block==Blocks.AIR)return false;
        return s.getFluidState().is(FluidTags.LAVA)||block==Blocks.FIRE||block==Blocks.SOUL_FIRE
                ||block==Blocks.CACTUS||block==Blocks.SWEET_BERRY_BUSH||block==Blocks.WITHER_ROSE
                ||block==Blocks.MAGMA_BLOCK||block==Blocks.POWDER_SNOW
                ||((block==Blocks.CAMPFIRE||block==Blocks.SOUL_CAMPFIRE)
                &&s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT));
    }
    // These are populated only inside one synchronous expansion. In particular,
    // a same-tick block edit between planning and execution must be visible.
    private static final int CELLS=256;
    private final long[] coordinates=new long[CELLS];
    private final BlockState[] states=new BlockState[CELLS];
    private final AABB[] regions=new AABB[CELLS];
    private final AABB[] obstacles=new AABB[CELLS];
    private final boolean[] actorFree=new boolean[CELLS];
    private CollisionContext context;

    private BlockState safeState(BlockPos p){
        if(!expanding)return readSafeState(p);
        long key=p.asLong();
        if(BlockPos.getY(key)!=p.getY()||BlockPos.getX(key)!=p.getX()||BlockPos.getZ(key)!=p.getZ())return readSafeState(p);
        int slot=(p.getX()*31+p.getZ()*53+p.getY()*97)&(CELLS-1);
        if(states[slot]!=null&&coordinates[slot]==key)return states[slot];
        var state=readSafeState(p);
        coordinates[slot]=key;
        states[slot]=state;
        return state;
    }
    private BlockState readSafeState(BlockPos p){
        if(!loaded(p))return null;
        var state=level.getBlockState(p);
        return hazardous(state)?null:state;
    }
    boolean hazard(BlockPos p){return safeState(p)==null;}
    private boolean support(BlockPos p){
        var state=safeState(p);
        return state!=null&&!state.getCollisionShape(level,p,CollisionContext.of(chef)).isEmpty();
    }
    private boolean breakable(BlockPos p){
        var state=safeState(p);
        return state!=null&&state.getDestroySpeed(level,p)>=0&&!state.is(Blocks.BEDROCK);
    }
    private boolean hazardFree(AABB b){
        int x0=(int)Math.floor(b.minX), x1=(int)Math.floor(b.maxX);
        int y0=(int)Math.floor(b.minY), y1=(int)Math.floor(b.maxY);
        int z0=(int)Math.floor(b.minZ), z1=(int)Math.floor(b.maxZ);
        var cell=new BlockPos.MutableBlockPos();
        for(int z=z0;z<=z1;z++)
            for(int y=y0;y<=y1;y++)
                for(int x=x0;x<=x1;x++)
                {
                    var state=safeState(cell.set(x,y,z));
                    if(state==null)return false;
                    // A full cube strictly inside the body proves the exact native
                    // collision without walking the neighbouring block cursor.
                    if(expanding && !state.isAir() && b.maxX-x>1e-6 && x+1-b.minX>1e-6
                            && b.maxY-y>1e-6 && y+1-b.minY>1e-6 && b.maxZ-z>1e-6 && z+1-b.minZ>1e-6
                            && state.getCollisionShape(level,cell,context)==Shapes.block())return false;
                }
        return true;
    }
    private AABB body(Vec3 p){return new AABB(p.x-.299,p.y+.012,p.z-.299,p.x+.299,p.y+1.79,p.z+.299);}
    // Adjacent edges share many samples. Keep only the exact answers from this
    // actor's synchronous expansion, never across ticks or actual movement.
    private static final int SLOTS=1024, BODY_CLEAR=1, BODY_BLOCKED=2, SUPPORTED=4, UNSUPPORTED=8;
    private final Vec3[] points=new Vec3[SLOTS];
    private final byte[] answers=new byte[SLOTS];
    private boolean expanding;

    private boolean clear(Vec3 p){return probe(p,false);}
    private boolean floorSupported(Vec3 p){return probe(p,true);}
    private boolean safe(Spot p){return safeFooting(p.point());}

    private boolean probe(Vec3 p,boolean floor){
        probes++; // Preserve the work budget even on a hit.
        if(!expanding)return checkCollision(p,floor);
        // Quantization is only for the slot index. Distinct points never share answers.
        int hash=(int)(p.x*24)*73856093^(int)(p.y*24)*19349663^(int)(p.z*24)*83492791;
        int slot=(hash^(hash>>>16))&(SLOTS-1);
        int yes=floor?SUPPORTED:BODY_CLEAR, no=floor?UNSUPPORTED:BODY_BLOCKED;
        if(!p.equals(points[slot])){
            points[slot]=p;
            answers[slot]=0;
        }else if((answers[slot]&(yes|no))!=0)return (answers[slot]&yes)!=0;
        boolean result=checkCollision(p,floor);
        answers[slot]|=(byte)(result?yes:no);
        return result;
    }

    private boolean checkCollision(Vec3 p,boolean floor){
        if(!floor){
            AABB b=body(p);
            return hazardFree(b)&&unobstructed(b);
        }
        var cell=BlockPos.containing(p.x,p.y-.05,p.z);
        var state=safeState(cell);
        if(state==null)return false;
        // The sampled point is strictly inside the foot box. A full collision
        // cube at that point proves contact, even at the edge of a platform.
        if(expanding&&state.getCollisionShape(level,cell,context)==Shapes.block())return true;
        return !unobstructed(new AABB(p.x-.299,p.y-.075,p.z-.299,p.x+.299,p.y+.005,p.z+.299));
    }

    private boolean unobstructed(AABB b){
        if(!expanding)return level.noCollision(chef,b);
        int x=(int)Math.floor(b.minX),y=(int)Math.floor(b.minY),z=(int)Math.floor(b.minZ);
        int slot=(x*31+y*53+z*97)&(CELLS-1);
        AABB region=regions[slot];
        if(region==null||b.minX<region.minX||b.minY<region.minY||b.minZ<region.minZ
                ||b.maxX>region.maxX||b.maxY>region.maxY||b.maxZ>region.maxZ){
            // Enclose neighbouring samples without extending the native block cursor
            // to a new cell (and potentially another chunk) at a grid boundary.
            double inset=1e-5;
            region=new AABB(Math.min(b.minX,x+inset),Math.min(b.minY,y+inset),Math.min(b.minZ,z+inset),
                    Math.max(b.maxX,Math.ceil(b.maxX)-inset),Math.max(b.maxY,Math.ceil(b.maxY)-inset),
                    Math.max(b.maxZ,Math.ceil(b.maxZ)-inset));
            regions[slot]=region;
            // Keep a conservative bounding box for occupied regions. Samples
            // outside that box can skip the block scan just like vacant regions.
            // Cap the scan: on dense geometry leave the exact query to vanilla.
            AABB occupied=null;
            int shapes=0;
            for(var shape:level.getBlockCollisions(chef,region)){
                if(shape.isEmpty())continue;
                if(++shapes>4){occupied=region;break;}
                var bounds=shape.bounds();
                occupied=occupied==null?bounds:occupied.minmax(bounds);
            }
            obstacles[slot]=occupied;
            actorFree[slot]=level.noEntityCollision(chef,region);
        }
        // Never treat the bounding box itself as a collision. A stair can
        // overlap the player only in a subset of its volume.
        if(obstacles[slot]!=null&&obstacles[slot].intersects(b))return level.noCollision(chef,b);
        return (actorFree[slot]||level.noEntityCollision(chef,b))&&level.noBorderCollision(chef,b);
    }
    boolean grounded(){return chef.onGround()&&floorSupported(chef.position());}
    /** A deliberate lower route surface is distinct from the bottom of an unexpected trap. */
    boolean plannedGround(){
        var step=path.peek();if(step==null||!grounded())return false;
        var target=step.to.point();return Math.abs(target.y-chef.getY())<.65&&target.subtract(chef.position()).horizontalDistanceSqr()<2.25;
    }
    boolean supported(Vec3 point){return floorSupported(point);}
    boolean safeFooting(Vec3 point){return clear(point)&&floorSupported(point);}
    boolean stepSupported(Vec3 point){
        var body=chef.getBoundingBox().move(point.subtract(chef.position()));
        var sole=new AABB(body.minX,body.minY-1.125,body.minZ,body.maxX,body.minY-.02,body.maxZ);
        return level.getBlockCollisions(chef,sole).iterator().hasNext();
    }
    boolean plannedAirMovement(){
        var step=path.peek();
        return airborneJump||flightAim!=null||pillarLaunched
                ||step!=null&&(step.action==Action.DROP||step.action==Action.MINE_DOWN);
    }
    Vec3 nearbyLanding(Vec3 center,double maxY){return nearestSurface(center,3,maxY);}
    Vec3 landingSurface(Vec3 center){return nearestSurface(center,4);}
    Vec3 landingSurface(Vec3 center,double maxY){return nearestSurface(center,12,maxY);}
    boolean safeWalk(Vec3 point){return walkClear(chef.position(),point,true);}
    Vec3 surfaceAt(Vec3 point){
        return floors(null,(int)Math.floor(point.x),(int)Math.floor(point.z),chef.getY()-2.5,chef.getY()+1.05).stream()
                .min(Comparator.comparingDouble(p->Math.abs(p.y()-point.y))).map(Spot::point).orElse(null);
    }
    /** Existing surface-only planner, without accepting its incomplete-frontier fallback. */
    Vec3 reachableGround(Vec3 point){
        var start=actualStart();if(start==null)return null;var target=BlockPos.containing(point);
        var route=directSurface(start,target);
        return route!=null&&heuristic(route.spot,target)<.75?route.spot.point():null;
    }
    private Node exactSurface(BlockPos target){
        var start=actualStart();
        if(start==null)return null;
        return directSurface(start,target,true);
    }
    Vec3 startSurfaceRoute(Vec3 destination){
        beginTick(level.getServer().getTickCount());
        var target=BlockPos.containing(destination);
        var route=exactSurface(target);
        if(route==null)return null;
        reset("safer footing");
        goal=target;
        commit(route);
        return route.spot.point();
    }
    int retreatMargin(Vec3 point){
        int sides=0;
        for(var face:Direction.Plane.HORIZONTAL)if(floorSupported(point.add(face.getStepX()*1.5,0,face.getStepZ()*1.5)))sides++;
        return sides;
    }
    private Spot actualStart(){
        int x=chef.blockPosition().getX(),z=chef.blockPosition().getZ();
        List<Spot> candidates=new ArrayList<>(floors(null,x,z,chef.getY()-2.5,chef.getY()+.6));
        // The centre can already be over air while a corner of the actual hitbox is supported.
        // Recover a nearby launch cell rather than permanently halting an on-ground actor.
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
            if(dx==0&&dz==0)continue;
            candidates.addAll(floors(null,x+dx,z+dz,chef.getY()-.65,chef.getY()+.6));
        }
        return candidates.stream().min(Comparator.comparingDouble(p->Math.abs(p.y()-chef.getY())*4
                +p.point().subtract(chef.position()).horizontalDistanceSqr())).orElse(null);
    }
    private List<Spot> floors(Search work,int x,int z,double low,double high){
        FloorKey key=null;
        if(work!=null){
            key=new FloorKey(x,z,(int)Math.floor(low*16),(int)Math.ceil(high*16));
            var previous=work.floors.get(key);
            if(previous!=null)return previous;
        }
        TreeSet<Integer> heights=null;
        var cell=new BlockPos.MutableBlockPos();
        var collision=context;
        for(int y=(int)Math.floor(low)-2;y<=(int)Math.floor(high);y++){
            cell.set(x,y,z);
            var state=safeState(cell);
            if(state==null||state.is(Blocks.AIR))continue;
            if(collision==null)collision=CollisionContext.of(chef);
            var shape=state.getCollisionShape(level,cell,collision);
            if(shape.isEmpty())continue;
            if(shape==Shapes.block()){
                if(y+1>=low-.001&&y+1<=high+.001){
                    if(heights==null)heights=new TreeSet<>();
                    heights.add((y+1)*16);
                }
                continue;
            }
            for(AABB box:shape.toAabbs()){
                // Require support beneath the centre. Preserve every partial height.
                if(box.minX>.51||box.maxX<.49||box.minZ>.51||box.maxZ<.49)continue;
                double top=y+box.maxY;
                if(top>=low-.001&&top<=high+.001){
                    if(heights==null)heights=new TreeSet<>();
                    heights.add((int)Math.round(top*16));
                }
            }
        }
        if(heights==null){
            if(work!=null)work.floors.put(key,List.of());
            return List.of();
        }
        List<Spot> result=new ArrayList<>(heights.size());
        for(int height:heights){Spot p=new Spot(x,z,height);
            if(work==null?clear(p.point()):work.clearance.computeIfAbsent(p,key2->clear(key2.point())))result.add(p);}
        if(work!=null)work.floors.put(key,result);
        return result;
    }
    void findSpawnSurface(){
        Vec3 found=nearestSurface(chef.position(),12);
        if(found!=null){driver.rescue(found);lastGround=found;}
    }
    void returnFromVoid(){
        if(!driver.mayRescue())return;
        if(chef.tickCount<nextVoidAttempt)return;
        nextVoidAttempt=chef.tickCount+20;
        Vec3 found=lastGround!=null&&clear(lastGround)&&floorSupported(lastGround)?lastGround:null;
        if(found==null)found=nearestSurface(driver.destination(),24);
        if(found==null)found=nearestSurface(chef.position(),24);
        if(found!=null){driver.rescue(found);reset("void rescue");}
    }
    private Vec3 nearestSurface(Vec3 center,int radius){
        return nearestSurface(center,radius,Double.POSITIVE_INFINITY);
    }
    private Vec3 nearestSurface(Vec3 center,int radius,double maxY){
        Vec3 best=null;double distance=Double.POSITIVE_INFINITY;
        // Prefer nearby resident columns. Scan below canopy/roof rather than only four top cells.
        for(int r=0;r<=radius;r++)for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++){
            if(Math.max(Math.abs(dx),Math.abs(dz))!=r)continue;
            int x=(int)Math.floor(center.x)+dx,z=(int)Math.floor(center.z)+dz;
            if(!level.hasChunkAt(new BlockPos(x,0,z)))continue;
            int top=level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
            double high=Math.min(maxY,top+1),low=Math.max(level.getMinY(),Math.min(center.y-8,high-24));
            for(Spot s:floors(null,x,z,low,high)){
                double d=s.point().distanceToSqr(center);
                if(d<distance){distance=d;best=s.point();}
            }
            if(best!=null&&r>=3&&r*r>distance)return best;
        }
        return best;
    }
    /** Clearance of our own body precedes a graph whose nodes require free headroom. */
    boolean freeBody(){
        AABB standing=body(chef.position());
        BlockPos trapped=null;
        double nearest=Double.POSITIVE_INFINITY;
        for(BlockPos p:BlockPos.betweenClosed(BlockPos.containing(standing.minX,standing.minY,standing.minZ),
                BlockPos.containing(standing.maxX,standing.maxY,standing.maxZ))){
            if(!breakable(p))continue;
            boolean intersects=false;
            for(AABB shape:level.getBlockState(p).getCollisionShape(level,p,CollisionContext.of(chef)).toAabbs())
                if(shape.move(p).intersects(standing)){intersects=true;break;}
            if(!intersects)continue;
            double distance=Vec3.atCenterOf(p).distanceToSqr(chef.getEyePosition());
            if(distance<nearest){nearest=distance;trapped=p.immutable();}
        }
        if(trapped!=null){
            if(!escapingBody){reset("embedded body");escapingBody=true;}
            mine(trapped);return true;
        }
        if(escapingBody){reset("body freed");escapingBody=false;}
        // An unbreakable low ceiling is traversable in the actual prone pose.
        // Probe the full swept native body; never move through or erase bedrock.
        if(!clear(chef.position())&&chef.getBbHeight()<1.5&&floorSupported(chef.position())){
            Vec3 best=null;double score=Double.NEGATIVE_INFINITY;
            Vec3 toward=driver.destination().subtract(chef.position()).multiply(1,0,1).normalize();
            for(int i=0;i<16;i++){
                double a=i*Math.PI/8;Vec3 direction=new Vec3(Math.cos(a),0,Math.sin(a));
                Vec3 end=chef.position().add(direction.scale(1.25));boolean pass=true;
                for(int n=1;n<=5;n++){
                    Vec3 at=chef.position().lerp(end,n/5d);
                    AABB box=chef.getBoundingBox().move(at.subtract(chef.position())).deflate(.005);
                    if(!hazardFree(box)||!floorSupported(at)||!level.noCollision(chef,box)){pass=false;break;}
                }
                if(!pass)continue;
                double value=direction.dot(toward)+(clear(end)?2:0);
                if(value>score){score=value;best=end;}
            }
            if(best!=null){chef.setSprinting(false);driver.steer(best,false);return true;}
        }
        return false;
    }
    boolean preciseAction(){return placementWaiting||mining!=null||pillarLaunched;}
    /** Sub-block pursuit uses the real target, after checking the whole supported approach. */
    boolean closeGround(Vec3 destination){
        if(preciseAction()||Math.abs(destination.y-chef.getY())>.6
                ||destination.subtract(chef.position()).horizontalDistanceSqr()>9
                ||!walkClear(chef.position(),destination,true))return false;
        chef.setSprinting(true);driver.steer(destination,false,driver.lookPoint());return true;
    }
    void tick(){tick(false);}
    void tickOnExistingGround(){
        if(!BlockPos.containing(driver.destination()).equals(goal)||search!=null
                ||path.stream().anyMatch(step->step.action!=Action.WALK&&step.action!=Action.JUMP&&step.action!=Action.DROP))
            reset("safer footing");
        tick(true);
    }
    private void tick(boolean surfaceOnly){
        driver.crouch(false);
        beginTick(level.getServer().getTickCount());
        if(driver.nativeActions()){var available=driver.nativeTools();tools=available==null||available.isEmpty()?List.of(ItemStack.EMPTY):available;}
        if(driver.nativeActions()&&mining!=null&&!level.getBlockState(mining).equals(miningState))clearMining();
        if(chef.getY()<level.getMinY()-8){returnFromVoid();return;}
        if(chef.onGround()&&floorSupported(chef.position())&&clear(chef.position()))lastGround=chef.position();
        if(flightAim!=null){
            if(!chef.onGround()){chef.setSprinting(true);driver.steer(flightAim,false);return;}
            flightAim=null;
        }
        if(replan>0)replan--;
        failedSteps.entrySet().removeIf(e->e.getValue()<=chef.tickCount);
        BlockPos target=BlockPos.containing(driver.destination());
        if(goal==null)goal=target;
        else if(goal.distManhattan(target)>4&&(!airborneJump||chef.onGround())){
            // Finish the usable local prefix while searching from its endpoint. World
            // reads and edits remain on the server thread; slices retain their caches.
            search=null;goal=target;replan=0;
            while(path.size()>3)path.removeLast();
        }
        if(!path.isEmpty()&&mining==null&&pillarStep==null&&chef.onGround()&&chef.position().distanceToSqr(previous)<.001)stuck++;else stuck=0;
        previous=chef.position();
        if(stuck>(chef.horizontalCollision?6:24)){failedSteps.put(path.peek(),chef.tickCount+100);reset("stuck");goal=target;replan=3;}
        retireReached();
        // A short uphill leap can land against the near face before reaching its
        // waypoint. Re-arm its native jump promptly instead of waiting for the
        // two-second progress watchdog with an already-consumed launch latch.
        if(airborneJump&&chef.onGround()&&chef.tickCount>=nextJump-4)airborneJump=false;
        boolean extend=!path.isEmpty()&&path.size()<=3&&heuristic(path.getLast().to,target)>2;
        if(surfaceOnly){
            if(path.isEmpty()&&replan==0){
                var route=exactSurface(target);
                if(route!=null)commit(route);
                replan=8;
            }
        }else if(search!=null||replan==0&&(path.isEmpty()||extend)){plan(target);if(search==null)replan=8;}
        if(path.isEmpty()){
            if(chef.onGround()){
                Spot footing=actualStart();
                if(footing!=null&&footing.point().subtract(chef.position()).horizontalDistanceSqr()>.04
                        &&walkClear(chef.position(),footing.point(),false))
                    driver.steer(footing.point(),false,driver.lookPoint());
                else driver.halt();
            }
            return;
        }
        Step current=path.peek();
        if(current!=progressStep){progressStep=current;bestProgress=Double.NEGATIVE_INFINITY;progressAt=chef.tickCount;}
        Vec3 edge=current.to.point().subtract(current.from.point());
        double advance=chef.position().subtract(current.from.point()).dot(edge.normalize());
        if(advance>bestProgress+.15){bestProgress=advance;progressAt=chef.tickCount;}
        // A jump loop can repeatedly leave the ground without getting any closer.
        // Run-up has its own short deadline; it cannot suppress this watchdog forever.
        if(mining==null&&preparingJump==null&&chef.tickCount-progressAt>48){
            failedSteps.put(current,chef.tickCount+100);reset("no edge progress");driver.halt();return;
        }
        execute(path.peek());
    }
    private void retireReached(){
        while(!path.isEmpty()){
            Step s=path.peek();Vec3 to=s.to.point(),from=s.from.point(),now=chef.position();
            double dx=now.x-to.x,dz=now.z-to.z;
            Vec3 edge=to.subtract(from);double length=edge.horizontalDistanceSqr();
            double projection=length<.01?0:((now.x-from.x)*edge.x+(now.z-from.z)*edge.z)/length;
            double cross=length<.01?0:Math.abs((now.x-from.x)*edge.z-(now.z-from.z)*edge.x)/Math.sqrt(length);
            boolean reached=dx*dx+dz*dz<.13||(projection>=1&&cross<.45);
            if((s.action==Action.PILLAR||s.action==Action.MINE_UP))reached=dx*dx+dz*dz<.23;
            if(!reached||Math.abs(now.y-to.y)>.55||!floorSupported(to))break;
            if((s.action==Action.JUMP||s.action==Action.JUMP_BUILD||s.action==Action.PILLAR||s.action==Action.MINE_UP)&&!chef.onGround())break;
            path.remove();clearTakeoff();stuck=0;
        }
    }
    private void execute(Step step){
        Spot to=step.to;Vec3 next=to.point();
        if(!loaded(to.cell())){reset("unloaded step");driver.halt();return;}
        if(step.action==Action.JUMP_BUILD){jumpBuild(step);return;}
        if(step.action==Action.MINE||step.action==Action.MINE_DOWN){
            BlockPos obstacle=step.action==Action.MINE_DOWN?
                    obstacle(new Vec3(next.x,Math.max(next.y,chef.getY()-.9),next.z)):obstacle(next);
            if(obstacle!=null){mine(obstacle);return;}
            if(step.action==Action.MINE_DOWN&&!chef.onGround()){
                // A removed support may leave several air cells before the next floor.
                // Let gravity finish that fall instead of invalidating the still-solid lower landing.
                driver.halt();return;
            }
        }
        if(step.action==Action.RAMP){
            BlockPos block=BlockPos.containing(next.x,next.y-1,next.z);
            if(!support(block)){
                chef.setSprinting(false);
                if(chef.getBoundingBox().intersects(new AABB(block))){driver.steer(step.from.point(),false);return;}
                if(!place(block)){if(!placementWaiting){failedSteps.put(step,chef.tickCount+100);reset("ramp place "+lastPlacement);driver.halt();}return;}
                nextBuild=chef.tickCount+2;
            }
        }
        if(step.action==Action.PILLAR||step.action==Action.MINE_UP){
            {
                // A pillar must clear its native jump apex, not only the final
                // standing body. Otherwise the next ceiling clips every launch.
                BlockPos roof=obstacle(next.add(0,.25,0));
                if(roof!=null){mine(roof);return;}
            }
            BlockPos block=BlockPos.containing(next.x,next.y-1,next.z);
            if(!support(block)){
                if(!clear(next)){reset("pillar headroom");driver.halt();return;}
                chef.setSprinting(false);
                if(pillarStep!=step){pillarStep=step;pillarLaunched=false;pillarSettle=0;}
                if(!pillarLaunched){
                    // Ground friction settles the real actor before its jump. A zero-input jump
                    // must not inherit the preceding walk's horizontal momentum off the column.
                    if(!chef.onGround()){driver.halt();return;}
                    double centering=chef.position().subtract(step.from.point()).horizontalDistanceSqr();
                    var down=new Vec3(chef.getX(),block.getY(),chef.getZ());
                    if(centering>.0625){pillarSettle=0;driver.steer(step.from.point(),false,down);return;}
                    if(chef.getDeltaMovement().horizontalDistanceSqr()>.0025){
                        pillarSettle=0;
                        var motion=chef.getDeltaMovement();
                        driver.steer(step.from.point().add(-motion.x*3,0,-motion.z*3),false,down);return;
                    }
                    boolean equipped=driver.equip(new ItemStack(Items.COBBLESTONE,64));
                    boolean aimed=driver.aimAction(new Vec3(chef.getX(),block.getY(),chef.getZ()));
                    if(!equipped||!aimed){driver.halt();return;}
                    pillarLaunched=true;
                }
                driver.halt();
                if(chef.onGround()||chef.isInWater())driver.pillarJump();
                if(chef.getBoundingBox().minY>=block.getY()+1-.01&&chef.tickCount>=nextBuild){
                    if(!place(block)){if(!placementWaiting)reset("pillar place "+lastPlacement);return;}
                    nextBuild=chef.tickCount+2;
                }
                return;
            }
            // Keep looking at the column between placements, including the landing.
            // Walking to its centre would turn the camera back toward the victim every floor.
            driver.halt();
            driver.aimAction(new Vec3(chef.getX(),block.getY()+1,chef.getZ()));
            return;
        }
        if(step.action==Action.BRIDGE&&!floorSupported(next)){
            // Commit support ahead while still on the preceding block. No fake player sneak is assumed.
            chef.setSprinting(false);
            BlockPos block=BlockPos.containing(next.x,next.y-1,next.z);
            if(chef.tickCount<nextBuild){driver.halt();return;}
            if(!floorSupported(chef.position())||!clear(next)){reset("bridge support/headroom");driver.halt();return;}
            if(!place(block)){if(!placementWaiting){reset("bridge place "+lastPlacement);driver.halt();}return;}
            nextBuild=chef.tickCount+2;
        }
        if(!clear(next)||(!floorSupported(next)&&step.action!=Action.JUMP)){reset("invalid destination");driver.halt();return;}
        clearMining();
        boolean jump=step.action==Action.JUMP||step.action==Action.RAMP;
        if(jump){
            boolean launch=false;
            // Recheck a launch after terrain changes, but leave native flight in control after takeoff.
            if(!airborneJump&&chef.onGround()){
                if(!jumpClear(step.from,to)){reset("jump recheck");driver.halt();return;}
                // A bounded camera turn belongs before the run-up. Waiting to
                // face the bank only at the lip lets residual motion use up the
                // remaining support while the native jump is still unarmed.
                if(!driver.prepareJump(next)){driver.halt();return;}
                double length=Math.sqrt(step.from.point().subtract(next).horizontalDistanceSqr());
                if(length>3.2&&!prepareRunup(step))return;
                airborneJump=true;preparingJump=null;runway=null;nextJump=chef.tickCount+12;
                launch=true;
            }
            // A one-block stair rise needs an ordinary jump, not a sprint impulse
            // which throws the actor past its small diagonal landing.
            chef.setSprinting(to.y()-step.from.y()<=.61||next.subtract(step.from.point()).horizontalDistance()>2.2);
            // Landing on the near edge is already a successful leap. Walk the
            // remaining fraction instead of jumping again before retiring this step.
            driver.steer(next,launch||chef.isInWater()&&next.y>chef.getY()+.1,new Vec3(next.x,chef.getEyeY(),next.z));
            return;
        }
        boolean openRun=(step.action==Action.WALK||step.action==Action.DROP)
                &&chef.position().distanceToSqr(driver.destination())>9;
        Vec3 aim=next;
        Step aimStep=step;
        // String-pull short turns only after checking the complete body and every support.
        // Uneven ground must not force braking at every grid-cell centre.
        if(openRun&&step.action==Action.WALK){
            Iterator<Step> it=path.iterator();it.next();
            for(int i=0;i<3&&it.hasNext();i++){
                Step further=it.next();
                // Aim through a takeoff instead of braking on its cell centre.
                if(further.action==Action.JUMP&&further.from.equals(to)){
                    Vec3 approach=next.subtract(chef.position()).multiply(1,0,1);
                    Vec3 flight=further.to.point().subtract(next).multiply(1,0,1);
                    if(approach.lengthSqr()>.001&&approach.normalize().dot(flight.normalize())>.985)
                        aim=further.to.point();
                    break;
                }
                if(further.action!=Action.WALK||Math.abs(further.to.y()-to.y())>.6)break;
                if(Math.abs(further.to.y()-chef.getY())>.61||!walkClear(chef.position(),further.to.point(),true))break;
                aim=further.to.point();
                aimStep=further;
            }
        }
        // Discard only the prefix whose entire shortcut was collision/support tested.
        // Keeping its old head made the actor chase a waypoint behind it until stuck.
        while(path.peek()!=aimStep&&!path.isEmpty())path.remove();
        chef.setSprinting(openRun);
        boolean runningJump=false;
        if(openRun&&chef.onGround()&&!chef.isInWater()&&chef.tickCount>=nextJump
                &&step.action==Action.WALK&&flatRunway(chef.position(),aim)
                &&chef.position().subtract(driver.destination()).horizontalDistanceSqr()>25){
            Vec3 forward=aim.subtract(chef.position()).multiply(1,0,1);
            if(forward.horizontalDistanceSqr()>1){
                Vec3 landing=chef.position().add(forward.normalize().scale(4.25));
                List<Spot> ends=floors(null,(int)Math.floor(landing.x),(int)Math.floor(landing.z),chef.getY()-.4,chef.getY()+.2);
                Spot start=actualStart();
                for(Spot end:ends)if(start!=null&&walkClear(chef.position(),end.point(),true)&&jumpClear(start,end)){
                    runningJump=true;flightAim=end.point();nextJump=chef.tickCount+10;break;
                }
            }
        }
        // Level routes through water only need horizontal movement. Losing
        // ground contact for one tick must not start repeated swim impulses.
        boolean swimmingUp=chef.isInWater()&&aim.y>chef.getY()+.1;
        driver.steer(aim,runningJump||swimmingUp);
    }
    private Vec3 runway(Spot from,Spot to){
        if(!driver.canSprint())return null;
        Vec3 direction=to.point().subtract(from.point()).multiply(1,0,1).normalize();
        Vec3 behind=from.point().subtract(direction.scale(.4));
        return walkClear(behind,from.point(),true)?behind:null;
    }
    private boolean prepareRunup(Step step){
        Vec3 takeoff=step.from.point(),landing=step.to.point();
        Vec3 facing=new Vec3(landing.x,chef.getEyeY(),landing.z);
        Vec3 direction=landing.subtract(takeoff).multiply(1,0,1).normalize();
        Vec3 offset=chef.position().subtract(takeoff);
        double along=offset.x*direction.x+offset.z*direction.z;
        double lateral=Math.abs(offset.x*direction.z-offset.z*direction.x);
        Vec3 velocity=chef.getDeltaMovement();
        double speed=velocity.x*direction.x+velocity.z*direction.z;
        if(preparingJump!=step){
            preparingJump=step;runwayStarted=chef.tickCount;runwayPhase=1;runwayRetreats=0;
        }
        if(chef.tickCount-runwayStarted>24){
            failedSteps.put(step,chef.tickCount+100);reset("bounded takeoff deadline");driver.halt();return false;
        }
        // Finish a single short backstep before approaching again. The old forward
        // branch interrupted this retreat and repeated it forever near the lip.
        if(runwayPhase==0){
            chef.setSprinting(false);driver.steer(runway,false,facing);
            if(chef.position().subtract(runway).horizontalDistanceSqr()<.0256)runwayPhase=1;
            return false;
        }
        // Include the native +.2 sprint-jump impulse and subsequent air acceleration.
        // getDeltaMovement contains post-friction velocity; it is not ground travel speed.
        double required=landing.subtract(chef.position()).horizontalDistance()-.4;
        if(lateral<.38&&along<=.81&&nativeJumpReach(speed,landing.y-chef.getY())>=required)return true;
        double nextAdvance=Math.max(0,speed)+.1274;
        if(along+nextAdvance<=.78&&lateral<.38){
            chef.setSprinting(true);driver.steer(landing,false,facing);return false;
        }
        if(runwayRetreats==0){
            runway=runway(step.from,step.to);
            if(runway!=null&&walkClear(chef.position(),runway,true)){
                runwayRetreats++;runwayPhase=0;
                chef.setSprinting(false);driver.steer(runway,false,facing);return false;
            }
        }
        failedSteps.put(step,chef.tickCount+100);reset("takeoff lacks supported approach");driver.halt();return false;
    }
    private double nativeJumpReach(double speed,double rise){
        double forward=speed+.2,travel=0,y=0,vy=.42;
        for(int tick=0;tick<22;tick++){
            y+=vy;vy=(vy-.08)*.98;
            forward+=.026*.98;travel+=forward;forward*=.91;
            if(tick>4&&y<=rise+.01)break;
        }
        return travel;
    }
    private void jumpBuild(Step step){
        Vec3 landing=step.to.point();
        int dx=Integer.signum(step.to.x-step.from.x),dz=Integer.signum(step.to.z-step.from.z);
        BlockPos end=step.to.cell().below(),first=end.offset(dx,0,dz);
        if(!airborneJump){
            if(!chef.onGround()){driver.steer(landing,false);return;}
            // Prepare the hand and camera before takeoff. The far bank supplies real
            // attachment faces; no floating blocks or position/velocity teleports are used.
            Vec3 face=Vec3.atCenterOf(first).add(dx*.5,0,dz*.5);
            boolean equipped=driver.equip(new ItemStack(Items.COBBLESTONE,64));
            boolean aimed=driver.aimAction(face);
            if(!equipped||!aimed){driver.halt();return;}
            if(!prepareRunup(step))return;
            airborneJump=true;preparingJump=null;runway=null;
            chef.setSprinting(true);driver.steer(landing,true);return;
        }
        if(!chef.onGround()){
            // Extend the far bank towards the flight, one legal face-connected block
            // at a time. Equipment/aim/cooldown waits must never erase airborne input.
            BlockPos pending=!support(first)?first:!support(end)?end:null;
            if(pending!=null&&chef.tickCount>=nextBuild
                    &&Vec3.atCenterOf(pending).distanceToSqr(chef.getEyePosition())<=20.25)
                place(pending,0,new HashSet<>());
            chef.setSprinting(true);driver.steer(landing,false);return;
        }
        if(floorSupported(landing)){driver.steer(landing,false);return;}
        failedSteps.put(step,chef.tickCount+100);reset("airborne support not completed");
    }
    private BlockPos obstacle(Vec3 feet){
        AABB box=body(feet);
        for(BlockPos p:BlockPos.betweenClosed(BlockPos.containing(box.minX,box.minY,box.minZ),BlockPos.containing(box.maxX,box.maxY,box.maxZ))){
            if(!loaded(p))return p.immutable();
            for(AABB b:level.getBlockState(p).getCollisionShape(level,p,CollisionContext.of(chef)).toAabbs())
                if(b.move(p.getX(),p.getY(),p.getZ()).intersects(box))return p.immutable();
        }
        return null;
    }
    private boolean walkClear(Vec3 from,Vec3 to,boolean supported){
        int samples=Math.max(2,(int)Math.ceil(from.distanceTo(to)*4));
        for(int i=0;i<=samples;i++){
            double t=i/(double)samples;
            Vec3 p=from.lerp(to,t);
            // Native step resolution raises the actor before crossing the step's horizontal face.
            if(to.y>from.y&&to.y-from.y<=.61)p=new Vec3(p.x,to.y,p.z);
            // Walk off a half-step at its current floor height. Interpolating downward
            // would falsely put the body inside the trailing slab before its edge is cleared.
            if(from.y>to.y&&from.y-to.y<=.65&&i<samples)p=new Vec3(p.x,from.y,p.z);
            if(!clear(p))return to.y>from.y&&to.y-from.y<=1.05&&stepWalkClear(from,to);
            if(supported){
                boolean floor=false;
                for(double drop=0;drop<=.65;drop+=.125)if(floorSupported(drop==0?p:p.add(0,-drop,0))){floor=true;break;}
                if(!floor)return false;
            }
        }
        return true;
    }
    /** Sample the successive native .6 steps, including both halves of real stairs. */
    private boolean stepWalkClear(Vec3 from,Vec3 to){
        if(to.y-from.y<=0||to.y-from.y>1.05||from.subtract(to).horizontalDistance()>1.42)return false;
        double y=from.y;
        int samples=12;
        for(int i=0;i<=samples;i++){
            Vec3 horizontal=from.lerp(to,i/(double)samples);boolean found=false;
            for(double rise=0;rise<=.6001;rise+=.125){
                double candidate=Math.min(to.y,y+rise);
                Vec3 at=new Vec3(horizontal.x,candidate,horizontal.z);
                if(clear(at)&&floorSupported(at)){y=candidate;found=true;break;}
            }
            if(!found)return false;
        }
        return Math.abs(y-to.y)<.075;
    }
    /** Automatic sprint hops need a broad flat runway ahead, not a staircase/turn. */
    private boolean flatRunway(Vec3 from,Vec3 aim){
        Vec3 direction=aim.subtract(from).multiply(1,0,1);
        if(direction.horizontalDistance()<1.5)return false;
        Vec3 toward=driver.destination().subtract(from).multiply(1,0,1).normalize();
        if(direction.normalize().dot(toward)<.985)return false;
        direction=direction.normalize();Vec3 side=new Vec3(-direction.z,0,direction.x).scale(.3);
        // Leave supported braking room after the native airborne sprint impulse.
        for(int i=0;i<=26;i++){
            Vec3 at=from.add(direction.scale(i*.25));
            if(!clear(at)||!floorSupported(at)||!floorSupported(at.add(side))||!floorSupported(at.subtract(side)))return false;
        }
        return true;
    }
    private boolean jumpClear(Spot from,Spot to){
        return jumpClear(from,to,false);
    }
    private boolean jumpClear(Spot from,Spot to,boolean futureSupport){
        double dx=to.x-from.x,dz=to.z-from.z,distance=Math.sqrt(dx*dx+dz*dz);
        double rise=to.y()-from.y();
        if(distance>5.05||rise>1.05||rise< -2.5||!(futureSupport?clear(to.point()):safe(to)))return false;
        if(distance>1.5&&!driver.canSprint())return false;
        // Conservative native jump envelope (.42 launch, .08 gravity, .98 drag). Delayed
        // horizontal progress on ascent models pressing into a one-block step until feet clear it.
        double y=from.y(),vy=.42;
        List<Double> arc=new ArrayList<>();
        for(int tick=0;tick<18;tick++){
            y+=vy;vy=(vy-.08)*.98;arc.add(y);
            if(tick>4&&y<=to.y()+.08)break;
        }
        int ticks=arc.size();
        double edge=distance>3?.30:0;
        if(ticks<6||(distance-edge*2)/ticks>.4)return false;
        int wait=rise>.61?3:0;
        Vec3 direction=to.point().subtract(from.point()).multiply(1,0,1).normalize();
        Vec3 start=from.point().add(direction.scale(edge)),finish=to.point().subtract(direction.scale(edge));
        Vec3 prev=start;
        for(int i=0;i<ticks;i++){
            double t=Math.max(0,(i+1-wait)/(double)(ticks-wait));
            Vec3 horizontal=start.lerp(finish,t);
            Vec3 p=new Vec3(horizontal.x,Math.max(to.y(),arc.get(i)),horizontal.z);
            if(!walkClear(prev,p,false))return false;
            prev=p;
        }
        return true;
    }
    private static double heuristic(Spot p,BlockPos target){
        double dx=p.x-target.getX(),dz=p.z-target.getZ();
        return Math.max(0,Math.sqrt(dx*dx+dz*dz)-1.5)+Math.abs(p.y()-target.getY())*.7;
    }
    private Node directColumn(Spot start,BlockPos destination){
        if(!driver.hasBlocks())return null;
        double rise=destination.getY()-start.y();
        if(start.height%16!=0||rise<=2||rise>64)return null;
        Spot base=new Spot(destination.getX(),destination.getZ(),start.height);
        if(base.point().distanceToSqr(start.point())>144||!walkClear(start.point(),base.point(),true))return null;
        Node column=new Node(start,0,0,null,Action.WALK);
        // The whole supported approach and column must be possible before taking
        // this shortcut. A wall, real staircase, roof or gap falls back to the graph.
        while(!column.spot.equals(base)){
            Spot previous=column.spot;
            Spot next=new Spot(previous.x+Integer.signum(base.x-previous.x),
                    previous.z+Integer.signum(base.z-previous.z),start.height);
            if(!walkClear(previous.point(),next.point(),true))return null;
            column=new Node(next,column.cost+previous.point().distanceTo(next.point()),0,column,Action.WALK);
        }
        for(int i=1;i<rise;i++){
            Spot up=new Spot(base.x,base.z,start.height+i*16);
            if(!clear(up.point())||!replaceable(column.spot.cell()))return null;
            column=new Node(up,column.cost+4.2,0,column,Action.PILLAR);
        }
        return column;
    }
    private Node directSurface(Spot start,BlockPos destination){
        return directSurface(start,destination,false);
    }
    private Node directSurface(Spot start,BlockPos destination,boolean exact){
        Node current=new Node(start,0,0,null,Action.WALK);
        int started=probes;
        for(int i=0;i<24&&probes-started<720&&probes<GLOBAL_PROBES;i++){
            Spot from=current.spot;
            if(exact?from.cell().equals(destination):heuristic(from,destination)<.75)return current.parent==null?null:current;
            int dx=Integer.signum(destination.getX()-from.x),dz=Integer.signum(destination.getZ()-from.z);
            if(dx==0&&dz==0)return null;
            Node next=null;
            // This fast path never edits terrain. Obstructed/nonlinear routes retain the
            // general search frontier; straightforward noisy paths can start immediately.
            for(int length=1;length<=5&&next==null;length++){
                if(dx!=0&&dz!=0&&length>2)break;
                for(Spot to:floors(null,from.x+dx*length,from.z+dz*length,from.y()-2.5,from.y()+1.05)){
                    double rise=to.y()-from.y();
                    Action action=length>1||rise>.61&&!stepWalkClear(from.point(),to.point())?Action.JUMP:rise<-.65?Action.DROP:Action.WALK;
                    if(failedSteps.containsKey(new Step(from,to,action)))continue;
                    boolean possible=action==Action.JUMP?jumpClear(from,to):action==Action.DROP?
                            dropClear(from,to):walkClear(from.point(),to.point(),true);
                    if(!possible)continue;
                    double cost=current.cost+from.point().distanceTo(to.point())+(action==Action.JUMP?.65:0);
                    Node candidate=new Node(to,cost,cost+heuristic(to,destination),current,action);
                    if(next==null||candidate.estimate<next.estimate)next=candidate;
                }
            }
            if(next==null)return null;
            current=next;
        }
        if(exact)return current.parent!=null&&current.spot.cell().equals(destination)?current:null;
        return heuristic(start,destination)-heuristic(current.spot,destination)>12?current:null;
    }
    private void plan(BlockPos destination){
        if(budget<=0||probes>=GLOBAL_PROBES)return;
        if(search==null){
            goal=destination;
            Spot start=path.isEmpty()?actualStart():path.getLast().to;if(start==null)return;
            searches++;
            Node surface=directSurface(start,destination);
            if(surface!=null){commit(surface);return;}
            Node column=directColumn(start,destination);
            if(column!=null){commit(column);return;}
            search=new Search(start,destination);
        }
        beginSlice();
        try{expandSlice(search);}
        finally{endSlice();}
    }
    private void beginSlice(){
        context=CollisionContext.of(chef);
        expanding=true;
    }
    private void endSlice(){
        expanding=false;
        context=null;
        Arrays.fill(points,null);
        Arrays.fill(states,null);
        Arrays.fill(regions,null);
        Arrays.fill(obstacles,null);
    }
    private void expandSlice(Search work){
        int count=0,probeStart=probes;
        long sliceDeadline=Math.min(deadline,System.nanoTime()+6_000_000L);
        Node completed=null;
        while(!work.open.isEmpty()&&count<SLICE&&budget>0&&probes<GLOBAL_PROBES&&probes-probeStart<SLICE_PROBES
                &&System.nanoTime()<sliceDeadline){
            Node n=work.open.poll();count++;budget--;
            if(n.cost>work.costs.getOrDefault(n.spot,Double.POSITIVE_INFINITY))continue;
            work.expanded++;
            if(heuristic(n.spot,work.destination)<heuristic(work.best.spot,work.destination))work.best=n;
            if(heuristic(n.spot,work.destination)<.75&&n!=work.root){completed=n;break;}
            expand(work,n);
            if(work.expanded>=EDIT_LIMIT||work.open.size()>=MAX_OPEN)break;
        }
        if(completed!=null){commit(completed);return;}
        boolean exhausted=work.open.isEmpty()||work.expanded>=EDIT_LIMIT||work.open.size()>=MAX_OPEN;
        if(!exhausted)return; // Retain the entire frontier through detours and CPU slices.
        if(work.best!=work.root)commit(work.best);else{search=null;replan=12;}
    }
    private void commit(Node end){
        boolean starting=path.isEmpty();
        var continuation=new ArrayDeque<Step>();
        for(Node n=end;n.parent!=null;n=n.parent)continuation.addFirst(new Step(n.parent.spot,n.spot,n.action));
        path.addAll(continuation);search=null;
        if(starting)clearTakeoff();
    }
    private void expand(Search work,Node n){
        Spot s=n.spot;
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
            if(dx==0&&dz==0)continue;
            int x=s.x+dx,z=s.z+dz;
            if(Math.abs(x-work.start.x)>32||Math.abs(z-work.start.z)>32)continue;
            boolean ordinaryWalk=false;
            boolean plannedSupport=n.action==Action.BRIDGE||n.action==Action.JUMP_BUILD||n.action==Action.PILLAR||n.action==Action.MINE_UP||n.action==Action.RAMP;
            for(Spot p:floors(work,x,z,s.y()-2.5,s.y()+1.05)){
                double rise=p.y()-s.y();Action action;
                if(rise>.61&&!stepWalkClear(s.point(),p.point()))action=Action.JUMP;else if(rise<-.65)action=Action.DROP;else action=Action.WALK;
                boolean possible=work.links.computeIfAbsent(new Step(s,p,action),key->action==Action.JUMP?
                        jumpClear(s,p):action==Action.DROP?dropClear(s,p):walkClear(s.point(),p.point(),!plannedSupport));
                if(possible){
                    if(action==Action.WALK)ordinaryWalk=true;
                    offer(work,p,n.cost+Math.hypot(dx,dz)+(action==Action.JUMP?1.4:action==Action.DROP?.3:0),n,action);
                }
            }
            // Multi-cell parkour is considered before any construction edges. Diagonal corner
            // collisions are checked with the same complete mannequin box as cardinal movement.
            boolean launchClear=!ordinaryWalk&&clear(s.point().add(dx*.75,1.1,dz*.75));
            if(launchClear)for(int length=2;length<=driver.maxGapJump();length++){
                if(dx!=0&&dz!=0&&length>2)break;
                for(Spot p:floors(work,s.x+dx*length,s.z+dz*length,s.y()-1.2,s.y()+.65)){
                    if(jumpClear(s,p))offer(work,p,n.cost+Math.hypot(dx,dz)*length+.65,n,Action.JUMP);
                }
            }
            if(driver.mayJumpBuild()&&driver.hasBlocks()&&launchClear&&s.height%16==0&&(dx==0||dz==0)&&driver.canSprint()){
                for(int bankDistance=5;bankDistance<=6;bankDistance++){
                    BlockPos bank=new BlockPos(s.x+dx*bankDistance,(int)s.y()-1,s.z+dz*bankDistance);
                    Spot landing=new Spot(s.x+dx*(bankDistance-2),s.z+dz*(bankDistance-2),s.height);
                    BlockPos end=landing.cell().below(),first=end.offset(dx,0,dz);
                    Direction facing=Direction.getApproximateNearest(new Vec3(dx,0,dz)).getOpposite();
                    if(support(bank)&&level.getBlockState(bank).isFaceSturdy(level,bank,facing)
                            &&replaceable(first)&&replaceable(end)&&jumpClear(s,landing,true))
                        offer(work,landing,n.cost+bankDistance-2+2.4,n,Action.JUMP_BUILD);
                }
            }
            Spot flat=new Spot(x,z,s.height);
            BlockPos below=BlockPos.containing(x+.5,s.y()-1,z+.5);
            if((dx==0||dz==0)&&driver.hasBlocks()&&s.height%16==0&&!floorSupported(flat.point())&&clear(flat.point())&&replaceable(below))
                offer(work,flat,n.cost+Math.hypot(dx,dz)+1.8,n,Action.BRIDGE);
            if(s.height%16==0&&support(below)&&mineableBody(flat))offer(work,flat,n.cost+3+miningCost(flat),n,Action.MINE);
            if(driver.hasBlocks()&&s.height%16==0&&work.destination.getY()>s.y()+.7){
                Spot rising=new Spot(x,z,s.height+16);
                if(replaceable(flat.cell())&&clear(rising.point())&&Math.abs(rising.y()-work.start.y())<14)
                    offer(work,rising,n.cost+3.4+Math.hypot(dx,dz),n,Action.RAMP);
            }
        }
        if(work.destination.getY()<s.y()-.7&&s.height%16==0){
            for(int drop=1;drop<=16;drop++){
                Spot down=new Spot(s.x,s.z,s.height-drop*16);
                if(support(down.cell().below())&&mineableShaft(s,down))
                    offer(work,down,n.cost+2.2+drop*.3+miningCost(new Spot(s.x,s.z,s.height-16)),n,Action.MINE_DOWN);
            }
        }
        if(driver.hasBlocks()&&s.height%16==0&&work.destination.getY()>s.y()+.7){
            Spot up=new Spot(s.x,s.z,s.height+16);
            if(replaceable(s.cell())&&Math.abs(up.y()-work.start.y())<14){
                if(clear(up.point()))offer(work,up,n.cost+4.2,n,Action.PILLAR);
                else if(mineableBody(up))offer(work,up,n.cost+4.2+miningCost(up),n,Action.MINE_UP);
            }
        }
    }
    private boolean dropClear(Spot from,Spot to){
        // Walk off the edge before descending, rather than clipping diagonally through the ledge.
        Vec3 high=new Vec3(to.x+.5,from.y(),to.z+.5);
        if(!walkClear(from.point(),high,false))return false;
        return walkClear(high,to.point(),false)&&safe(to);
    }
    private boolean replaceable(BlockPos p){
        if(!loaded(p))return false;var state=level.getBlockState(p);
        // A real placed support replaces water or extinguishes fire before the actor
        // stands on it. These cells must agree with native block-item placement.
        return state.canBeReplaced()&&(!hazardous(state)||state.is(Blocks.FIRE)||state.is(Blocks.SOUL_FIRE));
    }
    private boolean mineableBody(Spot p){
        BlockPos obstacle=obstacle(p.point());
        if(obstacle==null||obstacle.getY()<p.cell().getY())return false;
        for(BlockPos b:BlockPos.betweenClosed(p.cell(),p.cell().above()))
            if(!level.getBlockState(b).getCollisionShape(level,b,CollisionContext.of(chef)).isEmpty()&&!breakable(b))return false;
        return true;
    }
    private boolean mineableShaft(Spot from,Spot to){
        boolean obstruction=false;
        for(int y=to.cell().getY();y<from.cell().getY();y++){
            BlockPos p=new BlockPos(from.x,y,from.z);
            var state=safeState(p);
            if(state==null)return false;
            if(!state.getCollisionShape(level,p,CollisionContext.of(chef)).isEmpty()){
                if(!breakable(p))return false;
                obstruction=true;
            }
        }
        return obstruction;
    }
    private double miningCost(Spot p){
        BlockPos obstacle=obstacle(p.point());
        return obstacle==null?0:Math.max(0,level.getBlockState(obstacle).getDestroySpeed(level,obstacle)*2);
    }
    private void offer(Search work,Spot p,double cost,Node parent,Action action){
        if(failedSteps.containsKey(new Step(parent.spot,p,action)))return;
        if(Math.abs(p.y()-work.start.y())>16||cost>=work.costs.getOrDefault(p,Double.POSITIVE_INFINITY)||work.costs.size()>=8192)return;
        double remaining=heuristic(p,work.destination);
        // Costs are sprint-distance equivalents, including time to turn/place/jump/mine.
        // Walking, parkour and edits compete from the first node; a long detour no longer
        // wins merely because the construction search was postponed until terrain exhausted.
        // Height can be gained along a staircase while covering horizontal ground.
        // Charge extra height only for the residual climb, rather than preferring an
        // early artificial tower beside a perfectly usable diagonal staircase.
        double horizontal=Math.hypot(work.destination.getX()-p.x,work.destination.getZ()-p.z);
        remaining+=Math.max(0,work.destination.getY()-p.y()-1-horizontal*.85)*3;
        work.costs.put(p,cost);work.open.add(new Node(p,cost,cost+remaining*1.25,parent,action));
    }
    private void clearMining(){
        if(driver.nativeActions())driver.abortMining();
        if(mining!=null)level.destroyBlockProgress(chef.getId(),mining,-1);
        mining=null;miningState=null;miningCause=null;progress=0;
    }
    private void mine(BlockPos pos){
        chef.setSprinting(false);driver.halt();
        if(Vec3.atCenterOf(pos).distanceToSqr(chef.getEyePosition())>20.25||!breakable(pos)){reset("mining reach/state");return;}
        BlockState state=level.getBlockState(pos);
        if(!pos.equals(mining)||!state.equals(miningState)){
            clearMining();mining=pos.immutable();miningState=state;
            miningCause=driver.items().indirectKills().coldCause(driver.owner(),false);
        }
        if(driver.nativeActions()){
            if(!driver.mine(pos)){reset("native mining rejected");driver.halt();}
            return;
        }
        ItemStack tool=tools.stream().max(Comparator.comparingDouble(t->t.getDestroySpeed(state))).orElse(tools.getFirst());
        if(!driver.equip(tool.copy())||!driver.aimAction(Vec3.atCenterOf(pos)))return;
        if(chef.tickCount%4==0)chef.swing(InteractionHand.MAIN_HAND,net.minecraft.world.item.component.SwingAnimation.DEFAULT,true);
        driver.acted(Vec3.atCenterOf(pos));
        if(chef.tickCount%4==0)level.playSound(null,pos,state.getSoundType().getHitSound(),net.minecraft.sounds.SoundSource.BLOCKS,.5f,1);
        float hardness=state.getDestroySpeed(level,pos);
        progress+=hardness==0?1:tool.getDestroySpeed(state)/hardness/(tool.isCorrectToolForDrops(state)||!state.requiresCorrectToolForDrops()?30:100);
        level.destroyBlockProgress(chef.getId(),pos,Math.min(9,(int)(progress*10)));
        if(progress<1)return;
        boolean own=placed.remove(pos);var blockEntity=level.getBlockEntity(pos);
        driver.items().indirectKills().trapChanges(level,miningCause,()->{
            driver.items().indirectKills().supportRemoved(level,miningCause,pos);
            if(!own&&(!state.requiresCorrectToolForDrops()||tool.isCorrectToolForDrops(state)))Block.dropResources(state,level,pos,blockEntity,chef,tool);
            level.levelEvent(2001,pos,Block.getId(state));level.removeBlock(pos,false);
        });
        clearMining();
    }
    /** A visible side face requires the eye to pass its plane while the body retains support. */
    private boolean bridgeEdge(BlockPos target){
        Vec3 stand=null,look=null;double best=Double.POSITIVE_INFINITY;
        for(Direction side:Direction.Plane.HORIZONTAL){
            var neighbor=target.relative(side);if(!support(neighbor))continue;
            var at=new Vec3(neighbor.getX()+.5-side.getStepX()*.58+side.getStepZ()*.08,chef.getY(),neighbor.getZ()+.5-side.getStepZ()*.58-side.getStepX()*.08);
            if(!clear(at)||!floorSupported(at))continue;double score=chef.position().distanceToSqr(at);
            if(score<best){best=score;stand=at;look=Vec3.atCenterOf(neighbor).add(-side.getStepX()*.5,.2,-side.getStepZ()*.5);}
        }
        if(stand==null||best>9)return false;
        placementWaiting=true;chef.setSprinting(false);
        if(best>.0016)driver.steer(stand,false,look);else{driver.halt();driver.aimAction(look);}
        driver.crouch(best<.20);
        lastPlacement="approaching visible face "+target;return true;
    }
    private boolean place(BlockPos pos){return place(pos,2,new HashSet<>());}
    private boolean place(BlockPos pos,int connect,Set<BlockPos> visited){
        placementWaiting=false;
        if(!visited.add(pos))return false;
        if(chef.tickCount<nextBuild){placementWaiting=true;driver.halt();return false;}
        if(!replaceable(pos)||Vec3.atCenterOf(pos).distanceToSqr(chef.getEyePosition())>20.25){lastPlacement="reach/replaceable "+pos;return false;}
        // Find a real collision face on a neighbour and aim at its surface, as a player's
        // block interaction would. Fluids/noncolliding decorations do not attach a bridge.
        Vec3 hit=null;Direction attached=null;
        for(Direction d:Direction.values()){
            BlockPos neighbour=pos.relative(d);
            if(!support(neighbour))continue;
            for(AABB shape:level.getBlockState(neighbour).getCollisionShape(level,neighbour,CollisionContext.of(chef)).toAabbs()){
                double face=switch(d){case DOWN->shape.maxY;case UP->1-shape.minY;case NORTH->shape.maxZ;case SOUTH->1-shape.minZ;case WEST->shape.maxX;case EAST->1-shape.minX;};
                if(face<.999)continue;
                Vec3 candidate=Vec3.atCenterOf(pos).add(d.getStepX()*.5,d.getStepY()*.5,d.getStepZ()*.5);
                if(d==Direction.DOWN||d==Direction.UP)candidate=new Vec3(
                        net.minecraft.util.Mth.clamp(chef.getX(),pos.getX()+.1,pos.getX()+.9),candidate.y,
                        net.minecraft.util.Mth.clamp(chef.getZ(),pos.getZ()+.1,pos.getZ()+.9));
                if(candidate.distanceToSqr(chef.getEyePosition())>20.25)continue;
                var ray=level.clip(new net.minecraft.world.level.ClipContext(chef.getEyePosition(),candidate.add(d.getStepX()*.01,d.getStepY()*.01,d.getStepZ()*.01),
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,chef));
                if(ray.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK&&ray.getBlockPos().equals(neighbour)&&ray.getDirection()==d.getOpposite()){hit=candidate;attached=d;break;}
            }
            if(hit!=null)break;
        }
        if(hit==null){
            if(chef.onGround()&&Math.abs(pos.getY()+1-chef.getY())<.15&&bridgeEdge(pos))return false;
            // Diagonals still require a visible, face-connected real block.
            if(connect>0)for(Direction side:Direction.values()){
                BlockPos elbow=pos.relative(side);
                if(!replaceable(elbow))continue;
                boolean built=place(elbow,connect-1,visited);
                if(built||placementWaiting){placementWaiting=true;return false;}
            }
            lastPlacement="no attached visible face "+pos;return false;
        }
        if(driver.nativeActions()){
            if(!driver.hasBlocks()||!driver.aimAction(hit)){placementWaiting=driver.hasBlocks();driver.halt();return false;}
            var actual=LbcBotActions.placement(chef,pos,4.5);
            if(actual==null){placementWaiting=true;driver.halt();return false;}
            boolean committed=driver.place(pos,actual);
            if(committed){driver.acted(hit);nextBuild=chef.tickCount+4;lastPlacement="native inventory placement "+pos;}
            else lastPlacement="native placement rejected "+pos;
            return committed;
        }
        BlockState state=Blocks.COBBLESTONE.defaultBlockState();
        if(!level.isUnobstructed(state,pos,CollisionContext.empty())){lastPlacement="entity collision "+pos;return false;}
        if(!driver.equip(new ItemStack(Items.COBBLESTONE,64))||!driver.aimAction(hit)){
            placementWaiting=true;driver.halt();return false;
        }
        if(LbcBotActions.placement(chef,pos,4.5)==null){placementWaiting=true;driver.halt();return false;}
        driver.acted(hit);
        chef.swing(InteractionHand.MAIN_HAND,net.minecraft.world.item.component.SwingAnimation.DEFAULT,true);
        driver.items().indirectKills().trapChanges(level,driver.items().indirectKills().coldCause(driver.owner(),false),()->level.setBlock(pos,state,3));
        if(!level.getBlockState(pos).is(Blocks.COBBLESTONE)){lastPlacement="world write rejected "+pos;return false;}
        level.playSound(null,pos,state.getSoundType().getPlaceSound(),net.minecraft.sounds.SoundSource.BLOCKS,1,.8f);
        level.gameEvent(chef,net.minecraft.world.level.gameevent.GameEvent.BLOCK_PLACE,pos);
        nextBuild=chef.tickCount+2;
        lastPlacement="placed "+pos;placed.add(pos.immutable());return true;
    }
}
