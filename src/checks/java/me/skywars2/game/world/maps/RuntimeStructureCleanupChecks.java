package me.skywars2.game.world.maps;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import me.skywars2.SkyWars2;
import me.skywars2.game.GameChecks;
import me.skywars2.game.GameController;
import me.skywars2.mixin.entities.ActorCheckpointAccess;
import me.skywars2.validation.mixin.MapValidationAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** Actual old-rune gallery crossing a previously journaled boundary, followed by ordinary same-mode replacement. */
public final class RuntimeStructureCleanupChecks {
    private static Scene active;
    private RuntimeStructureCleanupChecks(){}
    public static void run(GameController game){
        require(active==null&&game.inLobby()&&!game.maps().busy(),"exclusive ready lobby");
        var scene=new Scene(game);active=scene;
        try{scene.start();}catch(Throwable error){active=null;scene.close();throw error;}
    }
    public static void tick(GameController game){
        var scene=active;if(scene==null)return;
        try{
            if(!scene.step())return;
            active=null;scene.close();
            SkyWars2.LOGGER.info("[check] PASS rune-gallery-cleanup (native old FEHU gallery, 8 exact custom paintings/9 registry dimensions, boundary-straddling roof durable journal, completed same-mode map loader, all old structure cells cleared, lobby preserved)");
        }catch(Throwable error){active=null;scene.close();SkyWars2.LOGGER.error("[check] FAIL rune-gallery-cleanup",error);}
    }
    private static final class Scene {
        final GameController game;
        final MapManager maps;
        final MapValidationAccess.Manager access;
        final ServerPlayer owner;
        final String oldMap;
        final boolean oldBroken;
        final int started,mode;
        final StructureTemplate gallery;
        final List<Entity> actors=new ArrayList<>();
        final List<BlockPos> roof=new ArrayList<>();
        final List<BoundingBox> persisted=new ArrayList<>();
        final BlockPos lobby;
        final MapManager.BlockSnapshot lobbyBefore;
        BlockPos origin;
        BoundingBox bounds;
        CompletableFuture<Boolean> saved;
        int phase;
        boolean placed,replacementDone,replacementSuccess;
        Scene(GameController game){
            this.game=game;maps=game.maps();access=(MapValidationAccess.Manager)(Object)maps;
            owner=Objects.requireNonNull(game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha")));
            oldMap=game.config().mapId;oldBroken=game.config().broken;mode=game.config().gameMode;started=game.server().getTickCount();
            require(access.validation$sweptMode()==mode,"same-mode replacement must not use a whole-arena sweep");
            gallery=game.server().getStructureTemplateManager().get(Identifier.parse("lbc:item_gallery")).orElseThrow();
            require(gallery.getSize().getX()==38&&gallery.getSize().getY()==41&&gallery.getSize().getZ()==38,"real legacy gallery dimensions");
            lobby=access.validation$lobbyVisible().entrySet().stream()
                    .filter(e->e.getValue() instanceof MapManager.BlockSnapshot image&&!image.state().isAir())
                    .map(java.util.Map.Entry::getKey).findFirst().orElseThrow();
            lobbyBefore=maps.snapshot(lobby);
        }
        void start(){
            checkVariantResources();
            // The old footprint covers the bottom half of the gallery within one
            // 128-high band. Old code records only isolated top corners, so adjacent
            // full cells cannot accidentally hide the bug through bounds compaction.
            for(var candidate:List.of(new BlockPos(384,80,384),new BlockPos(-432,80,384),new BlockPos(384,80,-432),new BlockPos(-432,80,-432))){
                var test=gallery.getBoundingBox(new StructurePlaceSettings(),candidate);
                boolean clean=true;
                for(var pos:BlockPos.betweenClosed(test.minX(),test.minY(),test.minZ(),test.maxX(),test.maxY(),test.maxZ()))
                    if(maps.arenaTerrainAt(pos)||!maps.level().getBlockState(pos).isAir()){clean=false;break;}
                if(clean){origin=candidate;bounds=test;break;}
            }
            require(origin!=null,"empty gallery witness wholly outside existing map footprint");
            for(int x=bounds.minX()>>4;x<=bounds.maxX()>>4;x++)for(int z=bounds.minZ()>>4;z<=bounds.maxZ()>>4;z++){
                maps.recordBlockChange(new BlockPos(Math.max(bounds.minX(),x<<4),origin.getY(),Math.max(bounds.minZ(),z<<4)));
                maps.recordBlockChange(new BlockPos(Math.min(bounds.maxX(),(x<<4)+15),origin.getY()+20,Math.min(bounds.maxZ(),(z<<4)+15)));
            }
            flush();
        }
        void flush(){access.validation$flushChangedBlockBounds();saved=access.validation$lastBoundsWrite();require(saved!=null,"native journal submission");}
        boolean step() throws java.io.IOException {
            require(game.server().getTickCount()-started<1800,"bounded lobby fixture");
            if(phase<2)require(game.inLobby(),"placement occurs in the ready lobby");
            if(phase==0){
                if(!saved.isDone())return false;
                require(saved.getNow(false),"old recovery envelope persisted before rune");
                placed=true;
                maps.placeMapSlice(maps.level(),gallery,origin,new StructurePlaceSettings().setIgnoreEntities(false),2876L);
                collectActors();checkPaintings();
                for(int x=bounds.minX();x<=bounds.maxX();x++)for(int z=bounds.minZ();z<=bounds.maxZ();z++){
                    var pos=new BlockPos(x,bounds.maxY(),z);
                    if(!maps.level().getBlockState(pos).isAir())roof.add(pos);
                }
                require(roof.size()==100&&maps.level().getBlockState(origin.offset(12,40,12)).is(Blocks.CONCRETE_POWDER.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE)),"actual 100-cell roof includes the lost boundary witness");
                flush();phase=1;return false;
            }
            if(phase==1){
                if(!saved.isDone())return false;
                require(saved.getNow(false),"runtime gallery recovery bounds reached durable native journal");
                var json=JsonParser.parseString(Files.readString(access.validation$journal())).getAsJsonObject();
                require(json.get("dimension").getAsString().equals("minecraft:overworld")&&json.get("version").getAsInt()==2,"native durable dimension/version");
                for(var row:json.getAsJsonArray("bounds")){
                    var b=row.getAsJsonArray();persisted.add(new BoundingBox(b.get(0).getAsInt(),b.get(1).getAsInt(),b.get(2).getAsInt(),b.get(3).getAsInt(),b.get(4).getAsInt(),b.get(5).getAsInt()));
                }
                for(var pos:roof)require(persisted.stream().anyMatch(b->b.isInside(pos)),"EVERY roof cell recoverable from durable journal: "+pos);
                // Selecting the already-ready map is intentionally a GUI no-op. Use
                // the ordinary loader directly and require its completion callback.
                maps.load(oldMap,oldBroken,result->{replacementSuccess=result.success();replacementDone=true;});
                phase=2;return false;
            }
            if(!replacementDone||maps.busy())return false;
            require(replacementSuccess,"ordinary same-mode map loader completed successfully");
            if(!game.inLobby())return false;
            require(game.selectedMapReady()&&game.config().mapId.equals(oldMap)&&game.config().gameMode==mode,"same map/mode readiness restored");
            for(var pos:BlockPos.betweenClosed(bounds.minX(),bounds.minY(),bounds.minZ(),bounds.maxX(),bounds.maxY(),bounds.maxZ()))
                require(maps.level().getBlockState(pos).isAir(),"ALL old gallery cells cleared by ordinary replacement: "+pos);
            require(maps.snapshot(lobby).equals(lobbyBefore),"visible lobby and block entity data preserved");
            SkyWars2.LOGGER.info("[check] Gallery cleanup verified {} roof cells and {} total cells",roof.size(),38*41*38);
            return true;
        }
        void collectActors(){
            var manager=((ActorCheckpointAccess.LevelEntities)maps.level()).skywars2$manager();
            var storage=((ActorCheckpointAccess.Sections)manager).skywars2$sections();
            for(int x=bounds.minX()>>4;x<=bounds.maxX()>>4;x++)for(int z=bounds.minZ()>>4;z<=bounds.maxZ()>>4;z++)
                storage.getExistingSectionsInChunk(net.minecraft.world.level.ChunkPos.pack(x,z)).flatMap(s->s.getEntities())
                        .filter(e->!e.isRemoved()&&bounds.isInside(BlockPos.containing(e.position()))).forEach(actors::add);
        }
        void checkPaintings(){
            Set<String> expected=Set.of("baffled","justshish","harus","lolm","daeris","karich","vladislave","swarog");
            Set<String> actual=new HashSet<>();int count=0;
            for(var actor:actors)if(actor instanceof Painting painting){
                count++;var id=painting.getVariant().unwrapKey().orElseThrow().identifier();
                require(id.getNamespace().equals("lbc"),"gallery painting retained custom registry namespace: "+id);
                actual.add(id.getPath());
            }
            require(count==8&&actual.equals(expected),"all eight exact native custom gallery variants: "+actual);
        }
        void checkVariantResources(){
            var registry=game.server().registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT);
            for(var name:List.of("baffled","justshish","harus","lolm","daeris","karich","vladislave","swarog","roxy_4x3")){
                var id=Identifier.parse("lbc:"+name);
                try(var input=RuntimeStructureCleanupChecks.class.getResourceAsStream("/data/lbc/painting_variant/"+name+".json")){
                    require(input!=null,"authored painting JSON shipped: "+id);
                    var json=JsonParser.parseReader(new InputStreamReader(input,StandardCharsets.UTF_8)).getAsJsonObject();
                    var value=registry.getOrThrow(ResourceKey.create(Registries.PAINTING_VARIANT,id)).value();
                    require(value.width()==json.get("width").getAsInt()&&value.height()==json.get("height").getAsInt()
                            &&value.assetId().toString().equals(json.get("asset_id").getAsString()),"native painting dimensions/asset exactly match authored JSON: "+id);
                }catch(java.io.IOException error){throw new IllegalStateException(error);}
            }
        }
        void close(){
            for(var actor:actors)if(!actor.isRemoved())actor.discard();
            if(placed&&!maps.busy())for(var pos:BlockPos.betweenClosed(bounds.minX(),bounds.minY(),bounds.minZ(),bounds.maxX(),bounds.maxY(),bounds.maxZ()))
                if(!maps.level().getBlockState(pos).isAir())maps.restoreSnapshot(pos,MapManager.BlockSnapshot.air());
        }
    }
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("Runtime structure cleanup: "+why);}
}
