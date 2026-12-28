package me.skywars2.game.gui;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import me.skywars2.SkyWars2;
import me.skywars2.game.GameController;
import me.skywars2.game.modes.bedwars.LbcBedwarsArena;
import me.skywars2.game.modes.bedwars.LbcBedwarsRoleGuards;
import me.skywars2.game.world.maps.MapManager;
import me.skywars2.game.world.maps.NativeChunkLoad;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.structures.WoodlandMansionPieces;
import net.minecraft.world.level.levelgen.structure.structures.WoodlandMansionPieces.WoodlandMansionPiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.phys.Vec3;

/** Temporary scenery for one victory. Only detached template recipes run on the map worker. */
final class GingerbreadBuildings {
    private static final TicketType TICKET=new TicketType(0,TicketType.FLAG_LOADING|TicketType.FLAG_KEEP_DIMENSION_ACTIVE);
    private static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_SKIP_ALL_SIDEEFFECTS;
    private static final int FIRST=(-MapManager.OUTER_ARENA_LIMIT)>>4;
    private static final int WIDTH=(MapManager.OUTER_ARENA_LIMIT>>4)-FIRST+1;
    private final GameController game;
    private final ServerLevel level;
    private final String epoch;
    private final RandomSource random;
    private final NativeChunkLoad.ColdRequests cold=new NativeChunkLoad.ColdRequests(4,8);
    private final NativeChunkLoad.Leases.Area center,site;
    private final CompletableFuture<List<Plan>> cottages;
    private final CompletableFuture<List<Plan>> manors;
    private final AtomicBoolean cancelled=new AtomicBoolean();
    private final List<BlockPos> sites=new ArrayList<>();
    private int scanned,requestedHouses,requestedMansions,houses,mansions,roof;
    private boolean centerReady;
    private Placement current;

    GingerbreadBuildings(GameController game,ServerPlayer winner){
        this.game=game;
        level=game.maps().level();
        epoch=game.items().epoch();
        random=RandomSource.create(winner.getRandom().nextLong());
        var leases=new NativeChunkLoad.Leases(TICKET);
        center=leases.area(level);
        site=leases.area(level);
        var manager=game.server().getStructureTemplateManager();
        var blocks=game.server().registryAccess().lookupOrThrow(Registries.BLOCK);
        long seed=random.nextLong();
        var cancellation=cancelled;
        cottages=game.maps().computeFromSnapshot(()->houses(manager,blocks));
        manors=game.maps().computeFromSnapshot(()->{
            var rng=RandomSource.create(seed);
            var templates=new IdentityHashMap<StructureTemplate,List<Cell>>();
            return List.of(mansion(manager,blocks,templates,rng,cancellation),
                    mansion(manager,blocks,templates,rng,cancellation));
        });
    }

    void house(){if(!cancelled.get())requestedHouses++;}
    void mansion(){if(!cancelled.get()&&requestedMansions<2)requestedMansions++;}
    int housesPlaced(){return houses;}
    int mansionsPlaced(){return mansions;}
    boolean busy(){return !cancelled.get()&&(requestedHouses>houses||requestedMansions>mansions);}

    void stop(){
        if(cancelled.getAndSet(true))return;
        center.close();
        site.close();
        cottages.cancel(false);
        manors.cancel(false);
        sites.clear();
        current=null;
    }

    void tick(){
        if(cancelled.get())return;
        if(game.stage()!=GameController.Stage.ENDING||!game.items().currentEpoch(epoch)
                ||game.maps().busy()||game.maps().level()!=level){stop();return;}
        try{
            // Gather dispersed surface candidates during the intro, before the first house cue.
            if(scanned<WIDTH*WIDTH)sampleTerrain();
            var plans=manors.getNow(null);
            if(!centerReady&&plans!=null){
                int reach=Math.max(plans.get(0).radius,plans.get(1).radius);
                centerReady=resident(center,BlockPos.ZERO,reach);
            }
            if(!busy()||!LbcBedwarsRoleGuards.publication(level))return;
            if(current==null){
                if(houses<requestedHouses&&(!centerReady||mansions==requestedMansions)){
                    var choices=cottages.getNow(null);
                    if(choices==null)return;
                    var plan=choices.get(random.nextInt(choices.size()));
                    var at=nextSite(plan);
                    if(at==null)return;
                    current=new Placement(plan,at,false);
                }else{
                    if(!centerReady)return;
                    var plan=plans.get(mansions);
                    int y=mansions==0?surfaceAtCenter():roof+1;
                    if(y+plan.height>level.getMaxY())throw new IllegalStateException("Mansion above build height");
                    current=new Placement(plan,new BlockPos(0,y,0),true);
                }
            }
            if(!current.manor&&!current.started&&!resident(site,current.origin,current.plan.radius))return;
            if(current.advance()){
                if(current.manor){mansions++;roof=current.origin.getY()+current.plan.height-1;}
                else {houses++;site.close();}
                current=null;
            }
        }catch(RuntimeException failure){
            SkyWars2.LOGGER.error("Gingerbread scenery stopped",failure);
            stop();
        }
    }

    private boolean resident(NativeChunkLoad.Leases.Area area,BlockPos at,int radius){
        return switch(area.resident(Vec3.atCenterOf(at),radius,cold)){
            case READY->true;
            case WAITING->false;
            case FAILED->throw new IllegalStateException("Unable to load victory scenery footprint");
        };
    }

    private void sampleTerrain(){
        for(int i=0;i<64&&scanned<WIDTH*WIDTH;i++){
            int key=(scanned++*131)%(WIDTH*WIDTH);
            var chunk=level.getChunkSource().getChunkNow(FIRST+key%WIDTH,FIRST+key/WIDTH);
            if(chunk==null||!MapManager.hasTerrain(chunk))continue;
            int start=random.nextInt(256);
            for(int j=0;j<64;j++){
                int cell=(start+73*j)&255;
                int x=chunk.getPos().getMinBlockX()+(cell&15),z=chunk.getPos().getMinBlockZ()+(cell>>4);
                int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15);
                if(y>=level.getMinY()&&Math.max(Math.abs(x),Math.abs(z))<MapManager.OUTER_ARENA_LIMIT-8)
                    sites.add(new BlockPos(x,y+1,z));
            }
        }
    }

    private BlockPos nextSite(Plan plan){
        for(int i=0;i<64&&!sites.isEmpty();i++){
            int n=random.nextInt(sites.size());
            var at=sites.get(n);
            sites.set(n,sites.getLast());
            sites.removeLast();
            var chunk=level.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4);
            if(chunk==null||at.getY()+plan.height>level.getMaxY())continue;
            if(chunk.getHeight(Heightmap.Types.WORLD_SURFACE,at.getX()&15,at.getZ()&15)==at.getY()-1)return at;
        }
        if(sites.isEmpty()&&scanned==WIDTH*WIDTH)scanned=0;
        return null;
    }

    private int surfaceAtCenter(){
        // If a crater removed the center column, keep the same X/Z and use the closest
        // remaining island's height. Do not anchor the entrance corner at the origin.
        for(int radius=0;radius<=24;radius++)
            for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                if(Math.max(Math.abs(x),Math.abs(z))!=radius)continue;
                var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
                if(chunk==null)continue;
                int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15);
                if(y>=level.getMinY())return y+1;
            }
        return sites.stream().min(java.util.Comparator.comparingDouble(p->p.distSqr(BlockPos.ZERO)))
                .map(BlockPos::getY).orElse((int)game.maps().look().y);
    }

    private final class Placement {
        final Plan plan;
        final BlockPos origin;
        final boolean manor;
        int cursor;
        boolean started;
        Placement(Plan plan,BlockPos origin,boolean manor){this.plan=plan;this.origin=origin;this.manor=manor;}
        boolean advance(){
            if(!started){
                game.maps().recordGeneratedBounds(plan.bounds.moved(origin.getX(),origin.getY(),origin.getZ()));
                started=true;
            }
            long deadline=System.nanoTime()+4_000_000L;
            int end=Math.min(plan.cells.size(),cursor+2048);
            var arena=LbcBedwarsArena.at(level);
            while(cursor<end){
                var cell=plan.cells.get(cursor++);
                var pos=origin.offset(cell.at);
                if(arena==null||arena.allowsType(level,pos,cell.state))level.setBlock(pos,cell.state,FLAGS);
                if((cursor&15)==0&&System.nanoTime()>=deadline)break;
            }
            return cursor==plan.cells.size();
        }
    }

    private record Cell(BlockPos at,BlockState state){}
    private record Plan(List<Cell> cells,BoundingBox bounds,int radius,int height){}

    private static Plan centered(Map<BlockPos,BlockState> occupied){
        var box=BoundingBox.encapsulatingPositions(occupied.keySet()).orElseThrow();
        var center=box.getCenter();
        var anchor=new BlockPos(center.getX(),box.minY(),center.getZ());
        var bounds=box.moved(-anchor.getX(),-anchor.getY(),-anchor.getZ());
        var cells=new ArrayList<Cell>(occupied.size());
        occupied.forEach((at,state)->cells.add(new Cell(at.subtract(anchor),state)));
        // A Y-ordered sweep makes each storey rise visibly from the previous one.
        cells.sort(java.util.Comparator.comparing(Cell::at));
        return new Plan(List.copyOf(cells),bounds,Math.max(bounds.getXSpan(),bounds.getZSpan())/2,bounds.getYSpan());
    }

    private static List<Plan> houses(StructureTemplateManager manager,HolderLookup<Block> blocks){
        var plans=new ArrayList<Plan>();
        for(String name:List.of("small_house_1","small_house_2","small_house_3","small_house_4",
                "small_house_5","small_house_6","small_house_7","small_house_8","medium_house_1","medium_house_2",
                "big_house_1","armorer_house_1","fletcher_house_1","masons_house_1","shepherds_house_1")){
            var id=Identifier.parse("minecraft:village/plains/houses/plains_"+name);
            var cells=new HashMap<BlockPos,BlockState>();
            for(var cell:decode(manager.get(id).orElseThrow(),blocks))
                if(!cell.state.isAir())cells.put(cell.at,cell.state);
            plans.add(centered(cells));
        }
        return List.copyOf(plans);
    }

    private static Plan mansion(StructureTemplateManager manager,HolderLookup<Block> blocks,
                                Map<StructureTemplate,List<Cell>> templates,RandomSource random,AtomicBoolean cancelled){
        // Native woodland mansion layout generation without the woodland biome and
        // sea-level tests, which always reject floating SkyWars islands.
        var pieces=new ArrayList<WoodlandMansionPiece>();
        if(cancelled.get())throw new CancellationException();
        WoodlandMansionPieces.generateMansion(manager,BlockPos.ZERO,Rotation.getRandom(random),pieces,random);
        var cells=new HashMap<BlockPos,BlockState>();
        for(var piece:pieces){
            if(cancelled.get())throw new CancellationException();
            var settings=piece.placeSettings();
            var palette=new IdentityHashMap<BlockState,BlockState>();
            for(var cell:templates.computeIfAbsent(piece.template(),template->decode(template,blocks))){
                var pos=StructureTemplate.calculateRelativePosition(settings,cell.at).offset(piece.templatePosition());
                if(cell.state.isAir())cells.remove(pos);
                else cells.put(pos,palette.computeIfAbsent(cell.state,
                        state->state.mirror(settings.getMirror()).rotate(settings.getRotation())));
            }
        }
        return centered(cells);
    }

    // Only the shape belongs to this postgame effect. Never spawn villagers, illagers,
    // template markers or loot payloads on the finished map.
    private static List<Cell> decode(StructureTemplate template,HolderLookup<Block> blocks){
        var data=template.save(new CompoundTag());
        var palette=new ArrayList<BlockState>();
        for(var raw:data.getListOrEmpty("palette"))palette.add(NbtUtils.readBlockState(blocks,(CompoundTag)raw));
        var cells=new ArrayList<Cell>();
        for(var raw:data.getListOrEmpty("blocks")){
            var block=(CompoundTag)raw;
            var state=palette.get(block.getIntOr("state",0));
            if(state.is(Blocks.JIGSAW)){
                var target=block.getCompoundOrEmpty("nbt").getStringOr("final_state","minecraft:air");
                try{state=BlockStateParser.parseForBlock(blocks,target,false).blockState();}
                catch(CommandSyntaxException ignored){continue;}
            }
            if(state.is(Blocks.STRUCTURE_BLOCK)||state.is(Blocks.STRUCTURE_VOID))continue;
            var pos=block.getListOrEmpty("pos");
            cells.add(new Cell(new BlockPos(pos.getIntOr(0,0),pos.getIntOr(1,0),pos.getIntOr(2,0)),state));
        }
        return List.copyOf(cells);
    }
}
