package me.skywars2.game.match.events;

import java.util.ArrayList;
import java.util.Iterator;
import me.skywars2.game.GameController;
import me.skywars2.mixin.arena.ArenaChunkAccess;
import me.skywars2.mixin.world.NexusBiomeGenerationMixin.SectionBiomes;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.gamerules.GameRules;

/** Resident-only festive weather for the match world. */
public final class LbcNewYearSnowfall {
    public static final int MAX_SNOW_HEIGHT = 2;
    public static final int HOLDERS_PER_TICK = 64;
    public static final int SWEEP_PAUSE_TICKS = 20;

    private final GameController game;
    private ServerLevel level;
    private Holder<Biome> snowy;
    private int previousSnowHeight;
    private boolean active;
    private boolean prepared;
    private Iterator<ChunkHolder> sweep;
    private int sweepPause;

    public LbcNewYearSnowfall(GameController game) {
        this.game = game;
    }

    public boolean active() {
        return active;
    }

    public boolean prepared() {
        return prepared;
    }

    public void start() {
        stop();
        if (!game.config().eventNewYear) return;
        level = game.maps().level();
        snowy = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.SNOWY_PLAINS);
        previousSnowHeight = level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT);
        level.getGameRules().set(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT, MAX_SNOW_HEIGHT, game.server());
        active = true;
        weather(true);
    }

    private static void setWeather(ServerLevel level, boolean rain) {
        var weather = level.getWeatherData();
        weather.setClearWeatherTime(rain ? 0 : Integer.MAX_VALUE);
        weather.setRainTime(Integer.MAX_VALUE);
        weather.setThunderTime(Integer.MAX_VALUE);
        weather.setRaining(rain);
        weather.setThundering(false);
        // Set the interpolated strength too: clients and native precipitation start together.
        level.setRainLevel(rain ? 1 : 0);
        level.setThunderLevel(0);
    }

    // Both native strength setters also snap the previous value. The next weather
    // tick therefore sees no delta and never tells existing clients to stop snow.
    private static void publish(ServerPlayer player, boolean rain) {
        player.connection.send(new ClientboundGameEventPacket(rain
                ? ClientboundGameEventPacket.START_RAINING : ClientboundGameEventPacket.STOP_RAINING, 0));
        player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, rain ? 1 : 0));
        player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, 0));
    }

    private void weather(boolean rain) {
        setWeather(level, rain);
        for (var player : level.players()) publish(player, rain);
    }

    public static void clearLobbyWeather(ServerLevel level) {
        setWeather(level, false);
    }

    public static void syncLobbyWeather(ServerPlayer player) {
        publish(player, false);
    }

    /** Fabric supplies the full chunk on the server thread before its future is published. */
    public void loaded(ServerLevel world, LevelChunk chunk) {
        if (active && game.config().eventNewYear && world == level) makeSnowy(chunk);
    }

    private boolean makeSnowy(LevelChunk chunk) {
        var strategy = level.palettedContainerFactory().biomeStrategy();
        boolean changed = false;
        for (var section : chunk.getSections()) {
            if (section.getBiomes().bitsPerEntry() == 0 && section.getNoiseBiome(0, 0, 0).equals(snowy)) continue;
            // Each section owns its mutable palette. A single entry represents all 64 biome cells.
            ((SectionBiomes) section).skywars2$setBiomes(new PalettedContainer<>(snowy, strategy));
            changed = true;
        }
        if (changed) chunk.markUnsaved();
        return changed;
    }

    public void tick() {
        if (!active) return;
        if (!game.config().eventNewYear || !game.playing() || game.stage() == GameController.Stage.ENDING) {
            stop();
            return;
        }
        if (sweepPause > 0) {
            sweepPause--;
            return;
        }

        var chunkMap = level.getChunkSource().chunkMap;
        var visible = ((ArenaChunkAccess) chunkMap).skywars2$visibleChunks();
        // ChunkMap publishes a fresh map on promotion. Finish the current snapshot even
        // while chunks come and go, and check its holders against the latest publication.
        if (sweep == null) sweep = visible.values().iterator();
        ArrayList<ChunkAccess> changed = null;
        for (int count = 0; count < HOLDERS_PER_TICK && sweep.hasNext(); count++) {
            var holder = sweep.next();
            if (visible.get(holder.getPos().pack()) != holder) continue;
            if (holder.getChunkIfPresent(ChunkStatus.FULL) instanceof LevelChunk chunk && makeSnowy(chunk)) {
                if (changed == null) changed = new ArrayList<>();
                changed.add(chunk);
            }
        }
        if (changed != null) chunkMap.resendBiomesForChunks(changed);
        if (!sweep.hasNext()) {
            prepared = true;
            sweep = null;
            sweepPause = SWEEP_PAUSE_TICKS;
        }
    }

    public void stop() {
        if (active) {
            weather(false);
            level.getGameRules().set(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT, previousSnowHeight, game.server());
        }
        // Snowy palettes persist. Clear weather protects the lobby without keeping a world-sized undo image.
        active = false;
        prepared = false;
        sweep = null;
        sweepPause = 0;
        level = null;
        snowy = null;
    }
}
