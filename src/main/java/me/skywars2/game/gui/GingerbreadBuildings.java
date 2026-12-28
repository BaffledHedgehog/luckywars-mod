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
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.DyeColor;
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
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

/** Temporary scenery for one victory. Only detached template recipes run on the map worker. */
final class GingerbreadBuildings {
    private static final TicketType TICKET=new TicketType(0,TicketType.FLAG_LOADING|TicketType.FLAG_KEEP_DIMENSION_ACTIVE);
    private static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_SKIP_ALL_SIDEEFFECTS;
    private static final int FIRST=(-MapManager.OUTER_ARENA_LIMIT)>>4;
    private static final int WIDTH=(MapManager.OUTER_ARENA_LIMIT>>4)-FIRST+1;
    // The victory shader tiles the pastry over solid grid faces. Keep a warm base for the falling entities.
    private static final BlockState PASTRY=Blocks.DYED_TERRACOTTA.pick(DyeColor.BROWN).defaultBlockState();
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
    private final List<BlockPos> filledSites=new ArrayList<>();
    private final List<FallingBlockEntity> rain=new ArrayList<>();
    private int scanned,requestedHouses,requestedMansions,houses,mansions,roof;
    private int requestedFilled,filled,pillars;
    private boolean centerReady,roofRequested,fillRequested;
    private Placement current,roofCottage;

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
    void roofHouse(){roofRequested=true;}
    void fillRoofHouse(){fillRequested=true;}
    void nearHouses(){requestedFilled=5;}
    void surfaceHouses(){requestedFilled=13;}
    int filledHouses(){return filled+(roofCottage!=null&&roofCottage.filled?1:0);}
    int pillarCount(){return pillars;}
    int fallingCount(){return rain.size();}
    boolean busy(){return !cancelled.get()&&(requestedHouses>houses||requestedMansions>mansions
            ||roofRequested&&roofCottage==null||fillRequested&&roofCottage!=null&&!roofCottage.filled
            ||requestedFilled>filled);}

    void stop(){
        if(cancelled.getAndSet(true))return;
        center.close();
        site.close();
        cottages.cancel(false);
        manors.cancel(false);
        for(var block:rain)if(!block.isRemoved())block.discard();
        rain.clear();
        sites.clear();
        filledSites.clear();
        roofCottage=null;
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
            if(fillRequested&&roofCottage!=null&&!roofCottage.filled)roofCottage.fill();
            if(current==null){
                if(houses<requestedHouses&&(!centerReady||mansions==requestedMansions)){
                    var choices=cottages.getNow(null);
                    if(choices==null)return;
                    var plan=choices.get(random.nextInt(choices.size()));
                    var at=nextSite(plan);
                    if(at==null)return;
                    current=new Placement(plan,at,false);
                }else if(mansions<requestedMansions){
                    if(!centerReady)return;
                    var plan=plans.get(mansions);
                    int y=mansions==0?surfaceAtCenter():roof+1;
                    if(y+plan.height>level.getMaxY())throw new IllegalStateException("Mansion above build height");
                    current=new Placement(plan,new BlockPos(0,y,0),true);
                }else{
                    var choices=cottages.getNow(null);
                    if(choices==null||mansions!=2)return;
                    var plan=choices.get(random.nextInt(choices.size()));
                    if(roofRequested&&roofCottage==null){
                        // The request can precede the final manor slice on a slow server.
                        var at=surface(0,0,plan);
                        if(at==null)at=new BlockPos(0,roof+1,0);
                        current=new Placement(plan,at,false);
                    }else if(filled<requestedFilled){
                        var at=filledSite(plan);
                        if(at==null)return;
                        current=new Placement(plan,at,false);
                    }else return;
                }
            }
            if(!current.manor&&!current.started&&!resident(site,current.origin,current.plan.radius))return;
            if(current.advance()){
                if(current.manor){mansions++;roof=current.origin.getY()+current.plan.height-1;}
                else {
                    if(houses<requestedHouses)houses++;
                    else if(roofCottage==null){
                        roofCottage=current;
                        if(fillRequested)current.fill();
                    }else{
                        current.fill();
                        filledSites.add(current.origin);
                        filled++;
                    }
                    site.close();
                }
                current=null;
            }
        }catch(RuntimeException failure){
            SkyWars2.LOGGER.error("Gingerbread scenery stopped",failure);
            stop();
        }
    }

    private BlockPos surface(int x,int z,Plan plan){
        if(Math.max(Math.abs(x),Math.abs(z))+plan.radius>MapManager.OUTER_ARENA_LIMIT)return null;
        var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null)return null;
        int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15)+1;
        return y>level.getMinY()&&y+plan.height<=level.getMaxY()?new BlockPos(x,y,z):null;
    }

    private BlockPos filledSite(Plan plan){
        // Re-read the live surface. The compression pass can move an island after the intro scan.
        for(int i=0;i<64;i++){
            BlockPos at;
            if(filled>=5&&i<32&&!sites.isEmpty()){
                var sample=sites.get(random.nextInt(sites.size()));
                at=surface(sample.getX(),sample.getZ(),plan);
            }else{
                double angle=filled<5&&i<32?(filled+random.nextDouble()*.16)*Math.PI*2/5:random.nextDouble()*Math.PI*2;
                int radius=filled<5?16+random.nextInt(i<32?8:14):25+random.nextInt(23);
                at=surface((int)Math.round(radius*Math.cos(angle)),(int)Math.round(radius*Math.sin(angle)),plan);
            }
            if(at==null||closeTo(at,BlockPos.ZERO))continue;
            boolean clear=true;
            for(var placed:filledSites)if(closeTo(at,placed)){clear=false;break;}
            if(clear)return at;
        }
        return null;
    }

    private static boolean closeTo(BlockPos a,BlockPos b){
        return Math.abs(a.getX()-b.getX())<14&&Math.abs(a.getZ()-b.getZ())<14;
    }

    private boolean publishable(){
        return !cancelled.get()&&game.stage()==GameController.Stage.ENDING&&game.items().currentEpoch(epoch)
                &&!game.maps().busy()&&game.maps().level()==level&&LbcBedwarsRoleGuards.publication(level);
    }

    void pillar(){
        if(!publishable())return;
        for(int i=0;i<64;i++){
            var sample=i<48&&!sites.isEmpty()?sites.get(random.nextInt(sites.size()))
                    :new BlockPos(random.nextInt(65)-32,0,random.nextInt(65)-32);
            int x=sample.getX(),z=sample.getZ();
            if(!game.maps().arenaTerrainColumn(x,z)||level.getChunkSource().getChunkNow(x>>4,z>>4)==null)continue;
            int bottom=level.getMinY(),top=level.getMaxY()-1;
            if(level.getBlockState(new BlockPos(x,top,z)).is(PASTRY.getBlock()))continue;
            game.maps().recordGeneratedBounds(new BoundingBox(x,bottom,z,x,top,z));
            var arena=LbcBedwarsArena.at(level);
            var pos=new BlockPos.MutableBlockPos();
            for(int y=top;y>=bottom;y--){
                pos.set(x,y,z);
                if(arena==null||arena.allowsType(level,pos,PASTRY))level.setBlock(pos,PASTRY,FLAGS);
            }
            pillars++;
            return;
        }
    }

    void falling(ServerPlayer winner){
        if(winner==null||winner.level()!=level||!publishable())return;
        var origin=winner.blockPosition().above(5);
        if(origin.getY()>=level.getMaxY()||origin.getY()<level.getMinY())return;
        BlockPos at=null,occupied=null;
        for(int i=0;i<48;i++){
            var candidate=origin.offset(random.nextInt(11)-5,0,random.nextInt(11)-5);
            double dx=candidate.getX()+.5-winner.getX(),dz=candidate.getZ()+.5-winner.getZ();
            if(dx*dx+dz*dz>25||!MapManager.insideArena(candidate))continue;
            var chunk=level.getChunkSource().getChunkNow(candidate.getX()>>4,candidate.getZ()>>4);
            if(chunk==null)continue;
            if(!chunk.getBlockState(candidate).isAir()){occupied=candidate;continue;}
            at=candidate;
            int ground=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,candidate.getX()&15,candidate.getZ()&15);
            if(ground>=level.getMinY()&&ground<at.getY())break;
        }
        if(at==null){
            // The giant pastry may have completely enclosed the winner. Open one cell
            // for the falling actor rather than spawning inside a solid block.
            var arena=LbcBedwarsArena.at(level);
            if(occupied==null||arena!=null&&!arena.allowsRemoval(level,occupied))return;
            if(!level.setBlock(occupied,Blocks.AIR.defaultBlockState(),FLAGS))return;
            at=occupied;
        }
        var block=new FallingBlockEntity(EntityTypes.FALLING_BLOCK,level){
            @Override public boolean shouldBeSaved(){return false;}
        };
        var data=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,level.registryAccess());
        data.store("BlockState",BlockState.CODEC,PASTRY);
        data.putInt("Time",1);
        data.putBoolean("DropItem",false);
        data.putBoolean("HurtEntities",false);
        block.load(TagValueInput.create(ProblemReporter.DISCARDING,level.registryAccess(),data.buildResult()));
        block.setPos(at.getX()+.5,at.getY(),at.getZ()+.5);
        game.items().markCurrentItemEpoch(block);
        if(level.addFreshEntity(block))rain.add(block);
        else block.discard();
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
        boolean started,filled;
        Placement(Plan plan,BlockPos origin,boolean manor){this.plan=plan;this.origin=origin;this.manor=manor;}
        void fill(){
            // This volume already belongs to the house's recorded recovery bounds.
            var arena=LbcBedwarsArena.at(level);
            for(var cell:plan.interior){
                var pos=origin.offset(cell);
                if(arena==null||arena.allowsType(level,pos,PASTRY))level.setBlock(pos,PASTRY,FLAGS);
            }
            filled=true;
        }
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
    private record Plan(List<Cell> cells,BoundingBox bounds,int radius,int height,List<BlockPos> interior){}

    private static Plan centered(Map<BlockPos,BlockState> occupied,boolean cottage){
        var box=BoundingBox.encapsulatingPositions(occupied.keySet()).orElseThrow();
        var center=box.getCenter();
        var anchor=new BlockPos(center.getX(),box.minY(),center.getZ());
        var bounds=box.moved(-anchor.getX(),-anchor.getY(),-anchor.getZ());
        var cells=new ArrayList<Cell>(occupied.size());
        occupied.forEach((at,state)->cells.add(new Cell(at.subtract(anchor),state)));
        // A Y-ordered sweep makes each storey rise visibly from the previous one.
        cells.sort(java.util.Comparator.comparing(Cell::at));
        var interior=new ArrayList<BlockPos>();
        if(cottage){
            // Keep the roof, windows, doors and all furnishings intact. Only fill voids
            // enclosed on every axis, excluding outdoor porches and roof overhangs.
            for(var pos:BlockPos.betweenClosed(box.minX()+1,box.minY()+1,box.minZ()+1,
                    box.maxX()-1,box.maxY()-1,box.maxZ()-1)){
                if(occupied.containsKey(pos))continue;
                boolean inside=true;
                for(var direction:net.minecraft.core.Direction.values()){
                    var probe=pos.relative(direction);
                    while(box.isInside(probe)&&!occupied.containsKey(probe))probe=probe.relative(direction);
                    if(!box.isInside(probe)){inside=false;break;}
                }
                if(inside)interior.add(pos.subtract(anchor).immutable());
            }
        }
        return new Plan(List.copyOf(cells),bounds,Math.max(bounds.getXSpan(),bounds.getZSpan())/2,
                bounds.getYSpan(),List.copyOf(interior));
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
            var plan=centered(cells,true);
            if(!plan.interior.isEmpty())plans.add(plan);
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
        return centered(cells,false);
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
