package me.skywars2.game;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import me.skywars2.SkyWars2;
import me.skywars2.game.match.events.LbcNewYearSnowfall;
import me.skywars2.mixin.arena.ArenaChunkAccess;
import me.skywars2.mixin.world.NexusBiomeGenerationMixin.SectionBiomes;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.gamerules.GameRules;

/** Resident sweep, native biome packets and full-chunk load before publication. */
public final class NewYearSnowfallChecks {
    private NewYearSnowfallChecks() {}

    private record Snapshot(LevelChunk chunk, List<PalettedContainerRO<Holder<Biome>>> biomes, boolean unsaved) {
        Snapshot(LevelChunk chunk) {
            this(chunk, Arrays.stream(chunk.getSections()).map(LevelChunkSection::getBiomes).toList(), chunk.isUnsaved());
        }

        void restore() {
            for (int i = 0; i < biomes.size(); i++) {
                ((SectionBiomes) chunk.getSection(i)).skywars2$setBiomes(biomes.get(i));
            }
            if (!unsaved) chunk.tryMarkSaved();
        }
    }

    public static void run(GameController game) {
        require(game.playing(), "active match");
        var level = game.maps().level();
        var chunkMap = level.getChunkSource().chunkMap;
        var access = (ArenaChunkAccess) chunkMap;
        var visible = access.skywars2$visibleChunks();
        var audience = game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha"));
        require(audience != null && audience.level() == level, "native match viewer");
        var target = chunkMap.getChunkToSend(audience.chunkPosition().pack());
        require(target != null, "viewer center is ready to send");
        var saved = new ArrayList<Snapshot>();
        for (var holder : visible.values()) {
            if (holder.getChunkIfPresent(ChunkStatus.FULL) instanceof LevelChunk chunk) saved.add(new Snapshot(chunk));
        }
        require(saved.size() > LbcNewYearSnowfall.HOLDERS_PER_TICK, "resident load spans several sweep ticks");
        int sweepTicks = Math.ceilDiv(visible.size(), LbcNewYearSnowfall.HOLDERS_PER_TICK);

        var weather = level.getWeatherData();
        boolean rain = weather.isRaining();
        boolean thunder = weather.isThundering();
        int clear = weather.getClearWeatherTime();
        int rainTime = weather.getRainTime();
        int thunderTime = weather.getThunderTime();
        float rainLevel = level.getRainLevel(1);
        float thunderLevel = level.getThunderLevel(1);
        boolean event = game.config().eventNewYear;
        int snowHeight = level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT);
        var plains = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        var desert = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.DESERT);
        var snowfall = new LbcNewYearSnowfall(game);
        try (var client = new RegenerationBeltChecks.ScheduledClient(game, audience)) {
            level.getGameRules().set(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT, 3, game.server());
            game.config().eventNewYear = false;
            snowfall.start();
            require(!snowfall.active() && level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT) == 3,
                    "disabled event leaves native rule alone");
            for (var snapshot : saved) {
                for (var section : snapshot.chunk().getSections()) setUniform(level, section, plains);
            }
            var mixed = new PalettedContainer<>(plains, level.palettedContainerFactory().biomeStrategy());
            mixed.set(3, 3, 3, desert);
            ((SectionBiomes) target.getSections()[0]).skywars2$setBiomes(mixed);

            game.config().eventNewYear = true;
            client.packets().clear();
            snowfall.start();
            require(snowfall.active() && level.isRaining() && !level.isThundering(), "native match weather");
            verifyWeather(client, true);
            require(level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT) == 2, "match snowfall capped at two layers");

            long totalNanos = 0;
            long worstNanos = 0;
            int converted = 0;
            for (int tick = 0; tick < sweepTicks; tick++) {
                long started = System.nanoTime();
                snowfall.tick();
                long elapsed = System.nanoTime() - started;
                totalNanos += elapsed;
                worstNanos = Math.max(worstNanos, elapsed);
                int nowConverted = countSnowy(saved);
                require(nowConverted - converted <= LbcNewYearSnowfall.HOLDERS_PER_TICK, "bounded per-tick work");
                converted = nowConverted;
            }
            require(snowfall.prepared() && converted == saved.size(), "one full pass converts all resident chunks");
            for (var snapshot : saved) verifySnowy(snapshot.chunk().getSections());
            verifyBiomePacket(level, target, client.packets().stream()
                    .filter(ClientboundChunksBiomesPacket.class::isInstance)
                    .map(ClientboundChunksBiomesPacket.class::cast).toList());

            // Replace one section in an already converted live chunk. The next sweep must
            // find it by inspecting current palettes and update the viewer a second time.
            client.packets().clear();
            setUniform(level, target.getSections()[0], desert);
            for (int i = 0; i < sweepTicks + LbcNewYearSnowfall.SWEEP_PAUSE_TICKS; i++) snowfall.tick();
            verifySnowy(target.getSections());
            verifyBiomePacket(level, target, client.packets().stream()
                    .filter(ClientboundChunksBiomesPacket.class::isInstance)
                    .map(ClientboundChunksBiomesPacket.class::cast).toList());

            // A fresh native sender sees the same climate in the regular first chunk packet.
            var sender = client.listener().chunkSender;
            sender.markChunkPendingToSend(target);
            sender.sendNextChunks(audience);
            var full = client.packets().stream().filter(ClientboundLevelChunkWithLightPacket.class::isInstance)
                    .map(ClientboundLevelChunkWithLightPacket.class::cast)
                    .filter(packet -> packet.x() == target.getPos().x() && packet.z() == target.getPos().z())
                    .findFirst().orElseThrow(() -> new IllegalStateException("No native first chunk packet for later viewer"));
            verifyFullPacket(level, target, full.chunkData());

            // These native instances model callbacks before publication and after the same
            // position returns with a new chunk object. They never enter the holder map.
            var latePos = new ChunkPos(20_000, -20_000);
            require(!visible.containsKey(latePos.pack()), "detached load position");
            long callbackNanos = 0;
            for (int i = 0; i < 2; i++) {
                var late = new LevelChunk(level, latePos);
                setUniform(level, late.getSections()[0], desert);
                long started = System.nanoTime();
                snowfall.loaded(level, late);
                callbackNanos += System.nanoTime() - started;
                require(late.isUnsaved(), "pre-publication conversion marks native chunk dirty");
                verifySnowy(late.getSections());
                verifyFullPacket(level, late, new ClientboundLevelChunkPacketData(late));
            }
            for (var world : game.server().getAllLevels()) {
                if (world == level) continue;
                var other = new LevelChunk(world, latePos);
                setUniform(world, other.getSections()[0], desert);
                snowfall.loaded(world, other);
                require(other.getSections()[0].getNoiseBiome(0, 0, 0).is(Biomes.DESERT), "foreign dimension untouched");
            }
            require(access.skywars2$visibleChunks() == visible && !visible.containsKey(latePos.pack()),
                    "conversion adds no chunk holders or cold loads");

            game.config().eventNewYear = false;
            client.packets().clear();
            snowfall.tick();
            verifyWeather(client, false);
            require(!snowfall.active() && !snowfall.prepared() && !level.isRaining(), "disabled transition clears weather");
            require(level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT) == 3, "transition restores previous rule");
            game.config().eventNewYear = true;
            snowfall.start();
            require(snowfall.active() && level.isRaining(), "restart restores precipitation");
            client.packets().clear();
            snowfall.stop();
            require(!snowfall.active() && !snowfall.prepared() && !level.isRaining(), "stop clears weather and sweep");
            verifyWeather(client, false);
            client.packets().clear();
            snowfall.tick();
            snowfall.stop();
            require(client.packets().isEmpty(), "inactive snowfall sends no repeated packets");
            weather.setRaining(true);
            weather.setThundering(true);
            level.setRainLevel(1);
            level.setThunderLevel(1);
            LbcNewYearSnowfall.clearLobbyWeather(level);
            LbcNewYearSnowfall.syncLobbyWeather(audience);
            verifyWeather(client, false);
            require(!weather.isRaining() && !weather.isThundering() && weather.getClearWeatherTime() == Integer.MAX_VALUE
                    && level.getRainLevel(0) == 0 && level.getRainLevel(1) == 0
                    && level.getThunderLevel(0) == 0 && level.getThunderLevel(1) == 0,
                    "lobby clears active and interpolated weather even after a storm outside snowfall");
            SkyWars2.LOGGER.info("[check] PASS new-year-snowfall ({} resident chunks of {} holders in {} sweep ticks, {} us total, {} us peak; pre-publication and replacement callbacks {} us total; native full and repair packets; no cold loads; weather/lifecycle restored)",
                    converted, visible.size(), sweepTicks, totalNanos / 1_000, worstNanos / 1_000, callbackNanos / 1_000);
        } finally {
            snowfall.stop();
            game.config().eventNewYear = event;
            level.getGameRules().set(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT, snowHeight, game.server());
            weather.setClearWeatherTime(clear);
            weather.setRainTime(rainTime);
            weather.setThunderTime(thunderTime);
            weather.setRaining(rain);
            weather.setThundering(thunder);
            level.setRainLevel(rainLevel);
            level.setThunderLevel(thunderLevel);
            var restored = new ArrayList<ChunkAccess>(LbcNewYearSnowfall.HOLDERS_PER_TICK);
            for (var snapshot : saved) {
                snapshot.restore();
                restored.add(snapshot.chunk());
                if (restored.size() == LbcNewYearSnowfall.HOLDERS_PER_TICK) {
                    chunkMap.resendBiomesForChunks(restored);
                    restored.clear();
                }
            }
            if (!restored.isEmpty()) chunkMap.resendBiomesForChunks(restored);
        }
    }

    private static void verifyWeather(RegenerationBeltChecks.ScheduledClient client, boolean rain) {
        var updates = client.packets().stream().filter(ClientboundGameEventPacket.class::isInstance)
                .map(ClientboundGameEventPacket.class::cast).toList();
        require(updates.size() == 3 && updates.get(0).getEvent() == (rain
                        ? ClientboundGameEventPacket.START_RAINING : ClientboundGameEventPacket.STOP_RAINING)
                && updates.get(1).getEvent() == ClientboundGameEventPacket.RAIN_LEVEL_CHANGE
                && updates.get(1).getParam() == (rain ? 1 : 0)
                && updates.get(2).getEvent() == ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE
                && updates.get(2).getParam() == 0, "client weather state and intensities, rain=" + rain);
    }

    private static void setUniform(ServerLevel level, LevelChunkSection section, Holder<Biome> biome) {
        ((SectionBiomes) section).skywars2$setBiomes(new PalettedContainer<>(biome, level.palettedContainerFactory().biomeStrategy()));
    }

    private static int countSnowy(List<Snapshot> snapshots) {
        int count = 0;
        for (var snapshot : snapshots) {
            var sections = snapshot.chunk().getSections();
            if (sections[0].getNoiseBiome(0, 0, 0).is(Biomes.SNOWY_PLAINS)) count++;
        }
        return count;
    }

    private static void verifyBiomePacket(ServerLevel level, LevelChunk source, List<ClientboundChunksBiomesPacket> packets) {
        var payload = packets.stream().flatMap(packet -> packet.chunkBiomeData().stream())
                .filter(data -> data.pos().equals(source.getPos())).findFirst()
                .orElseThrow(() -> new IllegalStateException("No biome update packet for the resident viewer"));
        var rendered = new LevelChunk(level, source.getPos());
        var bytes = payload.getReadBuffer();
        for (var section : rendered.getSections()) section.readBiomes(bytes);
        require(!bytes.isReadable(), "native biome update fully decoded");
        verifySnowy(rendered.getSections());
    }

    private static void verifyFullPacket(ServerLevel level, LevelChunk source, ClientboundLevelChunkPacketData packet) {
        var rendered = new LevelChunk(level, source.getPos());
        var bytes = packet.getReadBuffer();
        for (var section : rendered.getSections()) section.read(bytes);
        require(!bytes.isReadable(), "native full chunk sections fully decoded");
        verifySnowy(rendered.getSections());
    }

    private static void verifySnowy(LevelChunkSection[] sections) {
        for (var section : sections) {
            require(section.getBiomes().bitsPerEntry() == 0, "compact single-biome palette");
            for (int x = 0; x < 4; x++) for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++) {
                require(section.getNoiseBiome(x, y, z).is(Biomes.SNOWY_PLAINS), "snow throughout the chunk's height");
            }
        }
    }

    private static void require(boolean value, String why) {
        if (!value) throw new IllegalStateException("New Year snowfall: " + why);
    }
}
