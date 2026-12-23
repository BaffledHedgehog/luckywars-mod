package me.skywars2.game;

import java.util.ArrayList;
import java.util.List;
import me.skywars2.SkyWars2;
import me.skywars2.game.match.events.LbcNewYearSnowfall;
import me.skywars2.mixin.arena.ArenaChunkAccess;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.gamerules.GameRules;

/** Resident native palettes/weather/rules, including disabled transitions and a future load callback. */
public final class NewYearSnowfallChecks {
    private NewYearSnowfallChecks(){}
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("New Year snowfall: "+why);}
    public static void run(GameController game){
        require(game.playing(),"active match");
        var level=game.maps().level();var chunks=((ArenaChunkAccess)level.getChunkSource().chunkMap).skywars2$visibleChunks();
        var chunk=level.getChunkSource().getChunkNow(game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha")).chunkPosition().x(),
                game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha")).chunkPosition().z());
        require(chunk!=null,"fixture resident chunk");
        List<LevelChunkSection> saved=new ArrayList<>();for(var section:chunk.getSections())saved.add(section.copy());
        var weather=level.getWeatherData();boolean rain=weather.isRaining(),thunder=weather.isThundering();
        int clear=weather.getClearWeatherTime(),rainTime=weather.getRainTime(),thunderTime=weather.getThunderTime();
        float rainLevel=level.getRainLevel(1),thunderLevel=level.getThunderLevel(1);
        boolean event=game.config().eventNewYear;int snowHeight=level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT);
        var snowfall=new LbcNewYearSnowfall(game);
        try{
            game.config().eventNewYear=false;snowfall.start();
            require(!snowfall.active()&&level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT)==snowHeight,"disabled event leaves native rule alone");
            game.config().eventNewYear=true;snowfall.start();
            require(snowfall.active()&&level.isRaining()&&!level.isThundering(),"match start native snowfall weather");
            require(level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT)==8,"legal maximum eight native snow layers");
            snowfall.loaded(level,chunk);int before=chunks.size();
            for(var world:game.server().getAllLevels())if(world!=level){
                snowfall.loaded(world,chunk);require(snowfall.pendingChunks()==1,"foreign dimensions rejected");
            }
            for(int i=0;i<(chunk.getSectionsCount()+LbcNewYearSnowfall.SECTIONS_PER_TICK-1)/LbcNewYearSnowfall.SECTIONS_PER_TICK;i++)snowfall.tick();
            for(var section:chunk.getSections())for(int x=0;x<4;x++)for(int y=0;y<4;y++)for(int z=0;z<4;z++)
                require(section.getNoiseBiome(x,y,z).is(Biomes.SNOWY_PLAINS),"all vertical biome cells converted");
            require(chunks.size()==before,"resident conversion creates no cold chunks");
            game.config().eventNewYear=false;snowfall.tick();
            require(!snowfall.active()&&!level.isRaining()&&snowfall.pendingChunks()==0,"disabled transition clears weather and queue");
            require(level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT)==snowHeight,"transition restores previous rule");
            game.config().eventNewYear=true;snowfall.start();snowfall.loaded(level,chunk);
            require(snowfall.pendingChunks()==1,"restart accepts later native full-chunk load");snowfall.stop();
            require(!level.isRaining()&&snowfall.pendingChunks()==0,"lobby/stop clears precipitation and work");
        }finally{
            snowfall.stop();game.config().eventNewYear=event;
            level.getGameRules().set(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT,snowHeight,game.server());
            weather.setClearWeatherTime(clear);weather.setRainTime(rainTime);weather.setThunderTime(thunderTime);
            weather.setRaining(rain);weather.setThundering(thunder);level.setRainLevel(rainLevel);level.setThunderLevel(thunderLevel);
            for(int i=0;i<saved.size();i++){
                var section=saved.get(i);chunk.getSection(i).fillBiomesFromNoise((x,y,z)->section.getNoiseBiome(x&3,y&3,z&3),
                        chunk.getPos().x()*4,chunk.getSectionYFromSectionIndex(i)*4,chunk.getPos().z()*4);
            }
            chunk.markUnsaved();level.getChunkSource().chunkMap.resendBiomesForChunks(List.of(chunk));
        }
        SkyWars2.LOGGER.info("[check] PASS new-year-snowfall (native weather/rule8, every vertical biome cell, bounded resident-only work, foreign-dimension rejection, disabled/stop/restart transitions)");
    }
}
