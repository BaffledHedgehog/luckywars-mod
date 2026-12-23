package me.skywars2.game.match.events;

import java.util.LinkedHashMap;
import java.util.List;
import me.skywars2.game.GameController;
import me.skywars2.mixin.arena.ArenaChunkAccess;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.gamerules.GameRules;

/** Resident-only festive climate. Never asks the chunk source to load terrain. */
public final class LbcNewYearSnowfall {
    public static final int MAX_SNOW_HEIGHT=8;
    public static final int SECTIONS_PER_TICK=8;
    private final GameController game;
    private ServerLevel level;
    private Holder<Biome> snowy;
    private int previousSnowHeight;
    private boolean active,scanComplete,hasCursor;
    private long cursor;
    private final LinkedHashMap<Long,Work> pending=new LinkedHashMap<>();
    private static final class Work {
        final LevelChunk chunk;
        int section;
        Work(LevelChunk chunk){this.chunk=chunk;}
    }
    public LbcNewYearSnowfall(GameController game){this.game=game;}
    public boolean active(){return active;}
    public int pendingChunks(){return pending.size();}
    public boolean prepared(){return active&&scanComplete&&pending.isEmpty();}
    public void start(){
        stop();
        if(!game.config().eventNewYear)return;
        level=game.maps().level();
        snowy=level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.SNOWY_PLAINS);
        previousSnowHeight=level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT);
        level.getGameRules().set(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT,MAX_SNOW_HEIGHT,game.server());
        active=true;scanComplete=hasCursor=false;
        weather(true);
    }
    private void weather(boolean rain){
        var weather=level.getWeatherData();
        weather.setClearWeatherTime(rain?0:Integer.MAX_VALUE);
        weather.setRainTime(Integer.MAX_VALUE);weather.setThunderTime(Integer.MAX_VALUE);
        weather.setRaining(rain);weather.setThundering(false);
        // Set the interpolated strength too: clients and native precipitation start together.
        level.setRainLevel(rain?1:0);level.setThunderLevel(0);
    }
    /** Hooked only after a native full chunk becomes resident; non-match dimensions are ignored. */
    public void loaded(ServerLevel world,LevelChunk chunk){
        if(!active||!game.config().eventNewYear||world!=level)return;
        pending.compute(chunk.getPos().pack(),(key,old)->old!=null&&old.chunk==chunk?old:new Work(chunk));
    }
    private void discover(){
        if(scanComplete)return;
        var chunks=((ArenaChunkAccess)level.getChunkSource().chunkMap).skywars2$visibleChunks();
        // A fresh bounded cursor tolerates map rehash/unloads between ticks. New chunks also
        // enter through loaded(); an unloaded cursor simply restarts discovery without loading.
        var keys=hasCursor&&chunks.containsKey(cursor)?chunks.keySet().iterator(cursor):chunks.keySet().iterator();
        for(int budget=0;budget<16&&keys.hasNext();budget++){
            cursor=keys.nextLong();hasCursor=true;
            var holder=chunks.get(cursor);
            if(holder!=null&&holder.getLatestChunk() instanceof LevelChunk chunk)loaded(level,chunk);
        }
        if(!keys.hasNext())scanComplete=true;
    }
    public void tick(){
        if(!active)return;
        if(!game.config().eventNewYear||!game.playing()||game.stage()==GameController.Stage.ENDING){stop();return;}
        discover();
        for(int budget=0;budget<SECTIONS_PER_TICK&&!pending.isEmpty();budget++){
            var entry=pending.entrySet().iterator().next();var work=entry.getValue();var chunk=work.chunk;
            var pos=chunk.getPos();
            if(level.getChunkSource().getChunkNow(pos.x(),pos.z())!=chunk){pending.remove(entry.getKey());continue;}
            chunk.getSection(work.section).fillBiomesFromNoise((x,y,z)->snowy,pos.x()*4,
                    chunk.getSectionYFromSectionIndex(work.section)*4,pos.z()*4);
            chunk.markUnsaved();
            if(++work.section==chunk.getSectionsCount()){
                level.getChunkSource().chunkMap.resendBiomesForChunks(List.of(chunk));
                pending.remove(entry.getKey());
            }
        }
    }
    public void stop(){
        if(active){
            weather(false);
            level.getGameRules().set(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT,previousSnowHeight,game.server());
        }
        // Snowy palettes deliberately persist: lobby safety comes from clear weather, without
        // retaining an unbounded undo image of every chunk explored during an infinite match.
        active=false;pending.clear();level=null;snowy=null;scanComplete=hasCursor=false;
    }
}
