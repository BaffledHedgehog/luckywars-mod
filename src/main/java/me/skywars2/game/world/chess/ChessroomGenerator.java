package me.skywars2.game.world.chess;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/** One-section infinite tiling: twenty playable floor blocks, enclosed by shared outer walls. */
public final class ChessroomGenerator extends ChunkGenerator {
    public static final int HEIGHT=16, INTERIOR=20, PERIOD=22, BOARD_OFFSET=3;
    public static final MapCodec<ChessroomGenerator> CODEC=RecordCodecBuilder.mapCodec(instance->instance.group(
            Biome.CODEC.fieldOf("biome").forGetter(generator->generator.biome)).apply(instance,ChessroomGenerator::new));
    private final Holder<Biome> biome;

    public ChessroomGenerator(Holder<Biome> biome){super(new FixedBiomeSource(biome));this.biome=biome;}
    public static void register(){Registry.register(BuiltInRegistries.CHUNK_GENERATOR,Identifier.parse("skywars2:chessroom"),CODEC);}
    @Override protected MapCodec<? extends ChunkGenerator> codec(){return CODEC;}
    public static BlockState floor(int x,int z){
        int localX=Math.floorMod(x,PERIOD),localZ=Math.floorMod(z,PERIOD);
        if(wall(localX,localZ))return Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.GRAY).defaultBlockState();
        if(localX>=BOARD_OFFSET&&localX<BOARD_OFFSET+16&&localZ>=BOARD_OFFSET&&localZ<BOARD_OFFSET+16)
            return (((localX-BOARD_OFFSET)/2+(localZ-BOARD_OFFSET)/2)&1)==0
                    ?Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.BLACK).defaultBlockState():Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState();
        return Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.LIGHT_GRAY).defaultBlockState();
    }
    private static boolean wall(int x,int z){return x==0||x==PERIOD-1||z==0||z==PERIOD-1;}
    public static BlockState block(int x,int y,int z){
        if(y<0||y>=HEIGHT)return Blocks.AIR.defaultBlockState();
        if(y==0)return floor(x,z);
        if(y==HEIGHT-1)return Blocks.GLOWSTONE.defaultBlockState();
        return wall(Math.floorMod(x,PERIOD),Math.floorMod(z,PERIOD))?Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.GRAY).defaultBlockState():Blocks.AIR.defaultBlockState();
    }
    @Override public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk,Blender blender,RandomState random,
            StructureManager structures,BiomeManager biomes,WorldGenRegion region,Set<Holder<Biome>> skipped){
        var position=new BlockPos.MutableBlockPos();
        int startX=chunk.getPos().getMinBlockX(),startZ=chunk.getPos().getMinBlockZ();
        // Generation owns this unpublished chunk. No world callbacks, light updates or game-thread work queue.
        for(int x=startX;x<startX+16;x++)for(int z=startZ;z<startZ+16;z++)for(int y=0;y<HEIGHT;y++){
            var state=block(x,y,z);if(!state.isAir())chunk.setBlockState(position.set(x,y,z),state,0);
        }
        Heightmap.primeHeightmaps(chunk,Set.of(Heightmap.Types.WORLD_SURFACE_WG,Heightmap.Types.OCEAN_FLOOR_WG));
        return CompletableFuture.completedFuture(chunk);
    }
    @Override public int getBaseHeight(int x,int z,Heightmap.Types type,LevelHeightAccessor height,RandomState random){return HEIGHT;}
    @Override public NoiseColumn getBaseColumn(int x,int z,LevelHeightAccessor height,RandomState random){
        var states=new BlockState[HEIGHT];for(int y=0;y<HEIGHT;y++)states[y]=block(x,y,z);return new NoiseColumn(0,states);
    }
    @Override public void spawnOriginalMobs(WorldGenRegion region){}
    @Override public int getSpawnHeight(LevelHeightAccessor height){return 1;}
    @Override public int getGenDepth(){return HEIGHT;}
    @Override public int getMinY(){return 0;}
    @Override public int getSeaLevel(){return 0;}
    @Override public void addDebugScreenInfo(List<String> lines,RandomState random,BlockPos position,SamplerContext context){lines.add("Chessroom");}
}
