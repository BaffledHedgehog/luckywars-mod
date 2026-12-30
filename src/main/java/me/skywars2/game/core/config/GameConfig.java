package me.skywars2.game.core.config;

import net.minecraft.network.chat.Component;
import static me.skywars2.SkyWars2.text;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;

/** Persistent, server-wide settings for the next SkyWars match. */
public final class GameConfig {
    private static final Path FILE = Path.of("config", "luckywars", "game.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Boot-only dimension selection, controlled by game.json for the whole server. */
    public boolean parallelArenas = false;
    public int lives = 1;
    public int health = 20;
    public int countdownSeconds = 5;
    public int stageOneSeconds = 120;
    public int stageTwoSeconds = 360;
    public int endingSeconds = 10;
    public int stageOneEvent = 1;
    public int stageTwoEvent = 1;
    public int pvpMode = 2;
    /** TNT damage reduction in 20% steps (0..5); legacy default is protection IV. */
    public int tntProtection = 4;
    /** 1 normal SkyWars, 2 LuckyWars, 3 BedWars, 4 LuckyBedWars (last three await mechanics). */
    public int gameMode = 1;
    /** True: enemy beds require a direct player break; false: native terrain effects may break beds. */
    public boolean bedwarsDirectBedBreaking = true;
    /** Source LuckyWars category: 0 random, 1 disabled, 2..12 fixed match variants. */
    public int luckyModifier = 0;
    public int day = 1;
    /** Source settings: 0 hidden, 1 below name, 2 TAB, 3 both. */
    public int healthDisplay = 1;
    /** Source index, not a percentage: 0 / .001 / .01 / .1 / .4 / 1 / 10 percent. */
    public int imbaDropChance = 4;
    /** 0 SFW, 1 NSFW, 2 mixed, 3 none, 4 source cosmetic-prefix placeholder. */
    public int prefixes = 3;
    public boolean ranked = false;
    /** Independent per-player loot cursors over shared match/pool sequences; latched at match start. */
    public boolean synchroRanked = false;
    public boolean eventHalloween = false;
    public boolean eventNewYear = false;
    public boolean eventNovember = false;
    public boolean eventTournament = false;
    public boolean vanillaKits = true;
    public boolean vanillaSkills = true;
    public boolean lbcKits = true;
    public boolean lbcSkills = true;
    public boolean lbcLevelups = true;
    public boolean lbcChallenges = true;
    public boolean offhandWands;
    public int lbcLevelupLimit = 4;
    public int lbcTrinketLimit = 9;
    public boolean noBorders;
    public String mapId = "1";
    public boolean broken;
    /** Operator-only practice mode; independent of normal match settings and player tags. */
    public boolean developerMode;
    public int gamesPlayed;

    private transient Path destination = FILE;

    /** Server 1 keeps the existing game.json. Hub and side games never overwrite it. */
    public GameConfig forRoom(int room) {
        if (room == 1) return this;
        if (room < 0 || room > 3) throw new IllegalArgumentException("Invalid room");
        var copy = GSON.fromJson(GSON.toJsonTree(this), GameConfig.class);
        copy.destination = FILE.resolveSibling("room-" + room + ".json");
        if (room == 0) return copy;
        if (Files.isRegularFile(copy.destination)) {
            try (var reader = Files.newBufferedReader(copy.destination)) {
                var state = GSON.fromJson(reader, GameConfig.class);
                if (state == null || !validMapId(state.mapId))
                    throw new IllegalStateException("Invalid room config " + copy.destination);
                state.destination = copy.destination;
                state.parallelArenas = parallelArenas;
                state.clampTimings();
                return state;
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        copy.save();
        return copy;
    }

    public static GameConfig load() {
        GameConfig config = new GameConfig();
        if (!Files.isRegularFile(FILE)) {
            config.save();
            return config;
        }

        try (var reader = Files.newBufferedReader(FILE)) {
            var json = JsonParser.parseReader(reader);
            if (!json.isJsonObject()) throw new JsonParseException("Expected a JSON object");
            GameConfig loaded = GSON.fromJson(json, GameConfig.class);
            if (loaded == null) loaded = new GameConfig();
            loaded.clampTimings();
            if (!validMapId(loaded.mapId)) loaded.mapId = "1";
            return loaded;
        } catch (IOException e) {
            System.err.println("Could not read " + FILE + ": " + e.getMessage());
            return config;
        } catch (RuntimeException e) {
            backupCorruptFile();
            System.err.println("Invalid JSON in " + FILE + "; restored defaults: " + e.getMessage());
            config.save();
            return config;
        }
    }

    public void save() {
        // Сначала пишем временный файл и затем заменяем конфиг, чтобы сбой записи не оставил JSON наполовину.
        clampTimings();
        Path temporary = destination.resolveSibling(destination.getFileName() + ".tmp");
        try {
            Files.createDirectories(destination.getParent());
            Files.writeString(temporary, GSON.toJson(this));
            try {
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            System.err.println("Could not write " + destination + ": " + e.getMessage());
        } finally {
            try { Files.deleteIfExists(temporary); } catch (IOException ignored) { }
        }
    }

    /** Fresh defaults; the caller copies settings into the existing config and saves once. */
    public static GameConfig resetDefaults() {
        return new GameConfig();
    }

    private void clampTimings() {
        lives = clamp(lives, 1, 5);
        health = clamp(health, 1, 60);
        countdownSeconds = clamp(countdownSeconds, 0, 60);
        stageOneSeconds = clamp(stageOneSeconds, 0, 3600);
        stageTwoSeconds = clamp(stageTwoSeconds, 0, 7200);
        endingSeconds = clamp(endingSeconds, 0, 120);
        stageOneEvent = clamp(stageOneEvent, 0, 9);
        stageTwoEvent = clamp(stageTwoEvent, 0, 8);
        pvpMode = clamp(pvpMode, 1, 2);
        tntProtection = clamp(tntProtection, 0, 5);
        gameMode = clamp(gameMode, 1, 4);
        luckyModifier = clamp(luckyModifier, 0, 12);
        day = clamp(day, 1, 3);
        healthDisplay = clamp(healthDisplay,0,3);
        imbaDropChance = clamp(imbaDropChance,0,6);
        prefixes = clamp(prefixes,0,4);
        lbcLevelupLimit = clampLimit(lbcLevelupLimit);
        lbcTrinketLimit = Math.clamp(lbcTrinketLimit, 0, 12);
        gamesPlayed = Math.max(0, gamesPlayed);
    }

    private static int clampLimit(int limit) { return clamp(limit, 1, 12); }

    /** Keeps translated validation errors intact until they reach the client. */
    public static final class SettingError extends IllegalArgumentException {
        private final Component component;
        public SettingError(Component component) { super(component.getString()); this.component = component; }
        public Component component() { return component; }
    }

    public Component setSetting(String parameter, String rawValue) {
        if (parameter == null || rawValue == null) throw new SettingError(text("settings.arguments"));
        String key = parameter.trim().toLowerCase(java.util.Locale.ROOT);
        String value = rawValue.trim();
        String canonical;
        Object configured;
        switch (key) {
            case "lives" -> { configured = lives = integer(key, value, 1, 5); canonical = "lives"; }
            case "health" -> { configured = health = integer(key, value, 1, 60); canonical = "health"; }
            case "countdownseconds" -> { configured = countdownSeconds = integer(key, value, 0, 60); canonical = "countdownSeconds"; }
            case "stageoneseconds" -> { configured = stageOneSeconds = integer(key, value, 0, 3600); canonical = "stageOneSeconds"; }
            case "stagetwoseconds" -> { configured = stageTwoSeconds = integer(key, value, 0, 7200); canonical = "stageTwoSeconds"; }
            case "endingseconds" -> { configured = endingSeconds = integer(key, value, 0, 120); canonical = "endingSeconds"; }
            case "stageoneevent" -> { configured = stageOneEvent = integer(key, value, 0, 9); canonical = "stageOneEvent"; }
            case "stagetwoevent" -> { configured = stageTwoEvent = integer(key, value, 0, 8); canonical = "stageTwoEvent"; }
            case "pvpmode" -> { configured = pvpMode = integer(key, value, 1, 2); canonical = "pvpMode"; }
            case "tntprotection" -> { configured = tntProtection = integer(key, value, 0, 5); canonical = "tntProtection"; }
            case "gamemode" -> { configured = gameMode = integer(key, value, 1, 4); canonical = "gameMode"; }
            case "bedwarsdirectbedbreaking" -> { configured = bedwarsDirectBedBreaking = bool(key, value); canonical = "bedwarsDirectBedBreaking"; }
            case "luckymodifier" -> { configured = luckyModifier = integer(key, value, 0, 12); canonical = "luckyModifier"; }
            case "day" -> { configured = day = integer(key, value, 1, 3); canonical = "day"; }
            case "healthdisplay" -> { configured = healthDisplay = integer(key,value,0,3); canonical="healthDisplay"; }
            case "imbadropchance" -> { configured = imbaDropChance = integer(key,value,0,6); canonical="imbaDropChance"; }
            case "prefixes" -> { configured = prefixes = integer(key,value,0,4); canonical="prefixes"; }
            case "ranked" -> { configured = ranked = bool(key, value); canonical = "ranked"; }
            case "synchroranked" -> { configured = synchroRanked = bool(key, value); canonical = "synchroRanked"; }
            case "vanillakits" -> { configured = vanillaKits = bool(key, value); canonical = "vanillaKits"; }
            case "vanillaskills" -> { configured = vanillaSkills = bool(key, value); canonical = "vanillaSkills"; }
            case "lbckits" -> { configured = lbcKits = bool(key, value); canonical = "lbcKits"; }
            case "lbcskills" -> { configured = lbcSkills = bool(key, value); canonical = "lbcSkills"; }
            case "lbclevelups" -> { configured = lbcLevelups = bool(key, value); canonical = "lbcLevelups"; }
            case "lbcchallenges" -> { configured = lbcChallenges = bool(key, value); canonical = "lbcChallenges"; }
            case "offhandwands" -> { configured = offhandWands = bool(key, value); canonical = "offhandWands"; }
            case "lbcleveluplimit" -> { configured = lbcLevelupLimit = integer(key, value, 1, 12); canonical = "lbcLevelupLimit"; }
            case "lbctrinketlimit" -> { configured = lbcTrinketLimit = integer(key, value, 0, 12); canonical = "lbcTrinketLimit"; }
            case "noborders" -> { configured = noBorders = bool(key, value); canonical = "noBorders"; }
            default -> throw new SettingError(text("settings.unknown", parameter));
        }
        save();
        return text("settings.saved", canonical, configured instanceof Boolean enabled
                ? text(enabled ? "common.enabled" : "common.disabled") : configured);
    }

    /** Sets one of the persistent seasonal event flags. */
    public Component setEvent(String name, String rawValue) {
        if (name == null || rawValue == null) throw new SettingError(text("settings.arguments"));
        String key = name.trim().toLowerCase(java.util.Locale.ROOT);
        String value = rawValue.trim();
        String canonical = switch (key) {
            case "halloween", "new_year", "november", "tournament" -> "event." + key;
            default -> throw new SettingError(text("settings.unknown", "event " + name));
        };
        boolean configured = bool(canonical, value);
        switch (key) {
            case "halloween" -> eventHalloween = configured;
            case "new_year" -> eventNewYear = configured;
            case "november" -> eventNovember = configured;
            case "tournament" -> eventTournament = configured;
            default -> throw new AssertionError("Validated event name");
        }
        save();
        return text("settings.saved", canonical, text(configured ? "common.enabled" : "common.disabled"));
    }

    private static int integer(String key, String value, int min, int max) {
        final int parsed;
        try { parsed = Integer.parseInt(value); }
        catch (NumberFormatException e) { throw new SettingError(text("settings.integer", key, min, max)); }
        if (parsed < min || parsed > max) throw new SettingError(text("settings.range", key, min, max));
        return parsed;
    }

    private static boolean bool(String key, String value) {
        if (value.equalsIgnoreCase("true")) return true;
        if (value.equalsIgnoreCase("false")) return false;
        throw new SettingError(text("settings.boolean", key));
    }

    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }

    private static boolean validMapId(String id) {
        // Saved maps extend the bundled catalog; their format is validated here, availability by MapManager.
        if (id == null || !id.matches("[1-9][0-9]{0,9}b?")) return false;
        try { return Integer.parseInt(id.endsWith("b") ? id.substring(0,id.length()-1) : id)>0; }
        catch (NumberFormatException outsideNativeIds) { return false; }
    }

    private static void backupCorruptFile() {
        try {
            if (!Files.isRegularFile(FILE)) return;
            Path backup = FILE.resolveSibling(FILE.getFileName() + ".corrupt-" + System.currentTimeMillis() + ".bak");
            Files.copy(FILE, backup, StandardCopyOption.COPY_ATTRIBUTES);
        } catch (IOException e) {
            System.err.println("Could not back up malformed " + FILE + ": " + e.getMessage());
        }
    }
}
