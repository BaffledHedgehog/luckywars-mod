package me.skywars2.game.match.rooms;

import me.skywars2.SkyWars2;
import me.skywars2.game.GameController;
import me.skywars2.game.core.config.GameConfig;
import me.skywars2.game.gui.GameMenus;
import me.skywars2.game.gui.hud.LbcNameplates;
import me.skywars2.game.match.checkpoints.SharedTerrainJournal;
import me.skywars2.game.players.PlayerStore;
import me.skywars2.game.world.maps.MapManager;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import static me.skywars2.game.match.rooms.RoomDirectory.*;

/** One owner for each connection, independent of the dimension it visits.
 * The native server still owns networking, the scoreboard and shared dimensions.
 */
public final class RoomHost {
    private static volatile RoomHost instance;
    private static final ScopedValue<Room> CURRENT = ScopedValue.newInstance();
    private static final ResourceKey<Level> HUB_WORLD = key("skywars2:hub");
    private static final String ACTOR_TAG = "skywars2.room.";
    private final MinecraftServer server;
    private final Room[] rooms = new Room[GAMES + 1];
    private final Map<ServerLevel,Room> homes = new IdentityHashMap<>();
    private final Map<UUID,Room> members = new ConcurrentHashMap<>();
    private final Set<UUID> transferring = new HashSet<>();
    private final LbcNameplates nameplates;
    private int starting;
    private final MapManager.TemplatePool templates = new MapManager.TemplatePool();
    private final SharedTerrainJournal.Registry journals = new SharedTerrainJournal.Registry();

    public static SharedTerrainJournal.Registry terrainJournals() {
        var host = instance;
        return host == null ? null : host.journals;
    }

    public static void reload() {
        var host = instance;
        if (host != null) host.templates.invalidate();
    }
    private final ArrayDeque<ArenaWarmup> flat = new ArrayDeque<>();

    public static void register() { ArenaWarmup.register(); }

    private static ResourceKey<Level> key(String name) {
        return ResourceKey.create(Registries.DIMENSION, Identifier.parse(name));
    }

    private RoomHost(MinecraftServer server, GameConfig config, PlayerStore players) {
        this.server = server;
        for (int i = HUB; i <= GAMES; i++) {
            ResourceKey<Level> world = i == HUB ? HUB_WORLD : i == 1 ? Level.OVERWORLD : key("skywars2:arena_" + i);
            ResourceKey<Level> mirror = i == HUB ? null : i == 1 ? key("minecraft:imprinted") : key("skywars2:imprinted_" + i);
            var room = new Room(i, config.forRoom(i), players, Objects.requireNonNull(server.getLevel(world), world.toString()), mirror);
            rooms[i] = room;
            if (i >= 2) {
                flat.add(new ArenaWarmup(room.game.maps().level()));
                flat.add(new ArenaWarmup(Objects.requireNonNull(room.game.maps().mirror())));
            }
            homes.put(room.game.maps().level(), room);
            if (mirror != null) homes.put(Objects.requireNonNull(room.game.maps().mirror(), mirror.toString()), room);
        }
        // There is one native scoreboard and one connection per player. Retain the client's
        // projected teams across transfers, even when the viewing game changes its rules.
        nameplates = rooms[HUB].game.items().cosmetics().nameplates();
    }

    public static LbcNameplates nameplates(LbcNameplates fallback) {
        var host = instance;
        return host == null ? fallback : host.nameplates;
    }

    public static boolean transferring(ServerPlayer player) {
        var host = instance;
        return host != null && host.transferring.contains(player.getUUID());
    }

    /** The startup switch and the native set of dimensions must agree before assigning players. */
    public static GameController create(MinecraftServer server, GameConfig config, PlayerStore players) {
        if ((server.getLevel(HUB_WORLD) != null) != config.parallelArenas)
            throw new IllegalStateException("Check parallelArenas and remove obsolete external parallel-arenas data pack");
        if (server.getLevel(HUB_WORLD) == null) return null;
        var host = new RoomHost(server, config, players);
        instance = host;
        return host.rooms[HUB].game;
    }

    public static GameController current(GameController fallback) {
        return CURRENT.isBound() ? CURRENT.get().game : fallback;
    }

    public static int chessSlot(GameController game, int slot) {
        var host = instance;
        return host == null ? slot : slot * (GAMES + 1) + host.room(game).number;
    }

    public static boolean enabled() { return instance != null; }

    public static void quickFromHub(ServerPlayer player) {
        var host = instance;
        if (host != null) host.rooms[HUB].quick(player);
    }

    public static boolean isHub(GameController game) {
        var host = instance;
        return host != null && host.rooms[HUB].game == game;
    }

    public static GameController owner(ServerPlayer player, GameController fallback) {
        var host = instance;
        if (host == null || player == null) return fallback;
        var room = host.members.get(player.getUUID());
        return room == null ? host.rooms[HUB].game : room.game;
    }

    private Room room(GameController game) {
        for (var room : rooms) if (room.game == game) return room;
        throw new IllegalStateException("Controller is not part of this server");
    }

    public static List<ServerPlayer> players(GameController game) {
        var host = instance;
        return host == null ? game.server().getPlayerList().getPlayers() : host.room(game).players;
    }

    public static Iterable<ServerLevel> levels(GameController game) {
        var host = instance;
        if (host == null) return game.server().getAllLevels();
        var room = host.room(game);
        if (room.levels == null) {
            var result = new ArrayList<ServerLevel>();
            for (var level : game.server().getAllLevels())
                if (host.homes.getOrDefault(level, room) == room) result.add(level);
            room.levels = List.copyOf(result);
        }
        return room.levels;
    }

    public static boolean owns(GameController game, Entity actor) {
        var host = instance;
        return host == null || host.actorRoom(actor).game == game;
    }

    /** The shared dimensions have a single terrain, but not a shared roster. */
    public static boolean belongs(GameController game, Entity entity) {
        var host = instance;
        return host == null || host.actorRoom(entity).game == game;
    }

    public static ServerLevel portalReturn(ServerLevel from, Entity actor) {
        var host = instance;
        if (host == null || from.dimension() != Level.NETHER && from.dimension() != Level.END) return null;
        return host.actorRoom(actor).game.maps().level();
    }

    public static boolean crossMatch(Entity target, Entity attacker) {
        var host = instance;
        if (host == null || attacker == null || attacker == target) return false;
        return host.actorRoom(target) != host.actorRoom(attacker);
    }

    public static boolean privateLevel(GameController game, ServerLevel level) {
        var host = instance;
        return host == null || host.homes.get(level) == host.room(game);
    }

    public static boolean sharedLevel(ServerLevel level) {
        var host = instance;
        return host != null && level.getServer() == host.server && !host.homes.containsKey(level);
    }

    public static void run(GameController game, Runnable action) {
        var host = instance;
        if (host == null) action.run();
        else host.room(game).run(action);
    }

    public static void forEach(GameController fallback, java.util.function.Consumer<GameController> action) {
        var host = instance;
        if (host == null) action.accept(fallback);
        else for (var room : host.rooms) room.run(() -> action.accept(room.game));
    }

    public static void shutdown(GameController fallback) {
        try {
            if (instance != null) instance.flat.forEach(ArenaWarmup::close);
            forEach(fallback, GameController::shutdown);
        } finally {
            // All four controllers mutate one store. Flush once after the last
            // teardown, including a partial shutdown caused by a failed room.
            var host=instance;
            instance = null;
            if (host != null) host.rooms[HUB].game.players().save();
        }
    }

    public static net.minecraft.world.level.saveddata.WeatherData weather(ServerLevel level) {
        var host = instance;
        var room = host == null ? null : host.homes.get(level);
        return room == null ? null : room.weather;
    }

    public static net.minecraft.world.level.saveddata.WeatherData commandWeather() {
        return CURRENT.isBound() ? CURRENT.get().weather : null;
    }

    public static GameRules rules(ServerLevel level) {
        var host = instance;
        if (host == null) return null;
        var room = host.homes.get(level);
        if (room == null && CURRENT.isBound()) room = CURRENT.get();
        return room == null ? null : room.rules;
    }

    /** Do not tick idle, fully prepared private worlds. Shared worlds follow vanilla. */
    public static void tickWorld(ServerLevel level, java.util.function.BooleanSupplier budget, Runnable vanilla) {
        var host = instance;
        var room = host == null ? null : host.homes.get(level);
        if (room == null) vanilla.run();
        else if (room.game.vanity().busy()) {
            // The coordinator still needs incoming chunks during a multi-tick rewind.
            // Running native gameplay here would mutate already restored sections.
            room.run(() -> level.getChunkSource().tick(budget, false));
        }
        else if (!room.sleeping()) {
            room.lastWorldTick = host.server.getTickCount();
            room.run(vanilla);
        } else if (host.server.getTickCount() - room.lastWorldTick < 120 && level.getChunkSource().chunkMap.hasWork()) {
            // A completed map or a player leaving drops loading tickets at the
            // end of a tick. Drain the delayed unloads for a short grace period.
            // false skips gameplay, mob spawning and the player tracking pass.
            room.run(() -> level.getChunkSource().tick(budget, false));
        }
    }

    public static void tick(GameController fallback, java.util.function.Consumer<GameController> tick) {
        var host = instance;
        if (host == null) { tick.accept(fallback); return; }
        // Spread the initial template and chunk work across rooms, never across players joining.
        for (var room : host.rooms) {
            if (room.number > host.starting || room.idle()) continue;
            room.run(() -> tick.accept(room.game));
        }
        if (host.starting < GAMES && host.rooms[host.starting].ready()) {
            if (host.starting >= 1 && !host.flat.isEmpty()) {
                if (host.flat.peek().advance()) host.flat.remove();
                if (host.flat.size() > 2 * (GAMES - host.starting - 1)) return;
            }
            var next = host.rooms[++host.starting];
            next.run(next.game::startServer);
        }
        if (host.starting == GAMES && host.rooms[GAMES].ready()) {
            host.starting++;
            SkyWars2.LOGGER.info("[rooms] All three arenas ready");
        }
    }

    public static void world(ServerLevel level, Runnable action) {
        var host = instance;
        var room = host == null ? null : host.homes.get(level);
        if (room == null) action.run();
        else room.run(action);
    }

    public static void afterTick(GameController fallback) {
        var host = instance;
        if (host == null) {
            fallback.vanity().tick();
            fallback.itemQueue().endTick();
        } else for (var room : host.rooms) {
            if (room.number > host.starting || room.idle()) continue;
            room.run(() -> {
                room.game.vanity().tick();
                if (!room.game.vanity().busy()) room.game.itemQueue().endTick();
            });
        }
    }

    public static void login(ServerPlayer player, GameController fallback) {
        var host = instance;
        if (host == null) {
            fallback.items().mana().initializeResources(player);
            fallback.join(player);
        } else {
            // Only initial login follows the profile. Transfers and respawns keep
            // their explicit destination, and Carpet belongs to its spawning game.
            Room room;
            if (me.skywars2.game.entities.bots.LbcCarpetBots.simulated(player)) {
                room = CURRENT.orElse(host.rooms[HUB]);
            } else {
                var profile = fallback.players().get(player.getUUID());
                room = host.rooms[profile.autoJoinFirstLobby ? QUICK_DESTINATION : HUB];
            }
            room.attach(player);
        }
    }

    public static void logout(ServerPlayer player, GameController fallback) {
        var host = instance;
        if (host == null) { fallback.leave(player); return; }
        var room = host.members.get(player.getUUID());
        if (room != null && room.players.contains(player)) room.detach(player);
    }

    public static void respawn(ServerPlayer previous, ServerPlayer player) {
        var host = instance;
        if (host == null) return;
        var room = host.members.get(player.getUUID());
        if (room != null) room.replace(previous, player);
    }

    public static void packet(ServerPlayer player, Runnable handle) {
        var host = instance;
        var room = host == null ? null : host.members.get(player.getUUID());
        if (room == null) handle.run();
        else room.run(handle);
    }

    private Room actorRoom(Entity entity) {
        if (entity instanceof ServerPlayer player)
            return members.getOrDefault(player.getUUID(), CURRENT.orElse(rooms[HUB]));
        if (entity.level() instanceof ServerLevel level) {
            var room = homes.get(level);
            if (room != null) return room;
        }
        for (var room : rooms) if (entity.entityTags().contains(room.tag)) return room;
        return CURRENT.orElse(rooms[HUB]);
    }

    public static void actor(Entity entity, Runnable action) {
        var host = instance;
        if (host == null) action.run();
        else host.actorRoom(entity).run(action);
    }

    /** A player can be in a shared world while their own match is paused.
     * Death, disconnect and entity unload callbacks still use actor() unconditionally. */
    public static void tickActor(Entity entity, Runnable action) {
        var host = instance;
        if (host == null) { action.run(); return; }
        var room = host.actorRoom(entity);
        if (entity instanceof ServerPlayer player && room.game.vanity().blocked(player)) return;
        room.run(action);
    }

    /** A new entity may wait for its chunk to become visible. Its later
     * Fabric load event in a shared world can run outside the creator's scope. */
    public static void created(Entity entity) {
        var host=instance;
        if(host==null || !CURRENT.isBound() || entity instanceof ServerPlayer) return;
        var room=host.actorRoom(entity);
        if(room.number!=HUB)entity.entityTags().add(room.tag);
    }

    public static void loaded(Entity entity, Runnable action) {
        var host = instance;
        if (host == null) { action.run(); return; }
        var room = host.actorRoom(entity);
        if (room.number != HUB && !(entity instanceof ServerPlayer)) entity.entityTags().add(room.tag);
        room.run(action);
    }

    private final class Room implements RoomNavigation {
        final GameController game;
        final int number;
        final String tag;
        final GameRules rules;
        final net.minecraft.world.level.saveddata.WeatherData weather = new net.minecraft.world.level.saveddata.WeatherData();
        List<ServerLevel> levels;
        List<ServerPlayer> players = List.of();
        private Room(int number, GameConfig config, PlayerStore store, ServerLevel level, ResourceKey<Level> mirror) {
            this.number = number;
            tag = ACTOR_TAG + number;
            rules = server.getGameRules().copy(server.getWorldData().enabledFeatures());
            var maps = new MapManager(server, this::mode, level, mirror, number, templates);
            game = new GameController(server, config, store, maps);
            var menu = new GameMenus(server, game, config, store, maps);
            game.menus(menu);
            menu.rooms(this);
        }

        int mode() { return game == null ? 1 : game.gameMode(); }
        // The first game can start before the last arena finishes pre-generation.
        // Never block the next startup step on the end of that match.
        private boolean prepared;
        boolean ready() {
            if (!prepared && game.inLobby() && (hub() || game.selectedMapReady())) prepared = true;
            return prepared;
        }
        private int lastWorldTick;
        boolean sleeping() {
            return players.isEmpty() && game.inLobby() && !game.maps().busy() && !game.vanity().busy();
        }
        boolean idle() {
            return sleeping() && !game.pendingUnloads();
        }

        void run(Runnable task) {
            if (CURRENT.isBound() && CURRENT.get() == this) task.run();
            else ScopedValue.where(CURRENT, this).run(task);
        }

        void replace(ServerPlayer previous, ServerPlayer next) {
            var copy = new ArrayList<>(players);
            if (previous != null) copy.remove(previous);
            if (next != null) {
                copy.removeIf(p -> p.getUUID().equals(next.getUUID()));
                copy.add(next);
            }
            players = List.copyOf(copy);
        }

        void attach(ServerPlayer player) {
            members.put(player.getUUID(), this);
            replace(null, player);
            run(() -> {
                game.items().mana().initializeResources(player);
                game.join(player);
                me.skywars2.game.match.MatchSettings.syncHealthSlot(game, player);
            });
        }

        void detach(ServerPlayer player) {
            try {
                run(() -> game.leave(player));
            } finally {
                replace(player, null);
                members.remove(player.getUUID(), this);
            }
        }

        @Override public boolean hub() { return number == HUB; }

        Listing listing() {
            State state = !ready() ? State.PREPARING : switch (game.stage()) {
                case LOBBY -> game.inLobby() ? State.LOBBY : State.PREPARING;
                case COUNTDOWN -> State.COUNTDOWN;
                case ENDING -> State.ENDING;
                case LOADING -> State.PREPARING;
                default -> State.PLAYING;
            };
            var map = game.maps().info(game.config().mapId);
            boolean full = !game.mapCapacity(map, players.size() + 1);
            return new Listing(number,state,players.size(),state == State.PLAYING ? game.alivePlayers().size() : 0,
                    game.matchTicks() / 20 * 20,full);
        }

        @Override public List<Listing> listings() {
            var values = new ArrayList<Listing>(GAMES);
            for (int i=1;i<=GAMES;i++) values.add(rooms[i].listing());
            return List.copyOf(values);
        }

        @Override public void transfer(ServerPlayer player,int target) {
            UUID id = player.getUUID();
            if (!server.isSameThread() || members.get(id) != this || !players.contains(player)
                    || target < HUB || target > GAMES || target == number || !transferring.add(id)) return;
            try {
                var destination = rooms[target];
                if (!(game.canUseMenus(player) || game.isObserver(player)) || game.vanity().busy() || destination.game.vanity().busy()
                        || !destination.ready() || !hub() && target != HUB || !destination.game.inLobby() && !destination.game.playing()
                        || !destination.hub() && destination.game.inLobby() && destination.listing().full()) {
                    player.sendSystemMessage(Component.translatable("skywars2.rooms.unavailable"));
                    return;
                }
                player.closeContainer();
                detach(player);
                // The native dimension switch happens inside destination.join, after
                // membership changes. Retire the source room's indexes here while
                // the connection still belongs to the same player object.
                run(() -> {
                    game.cancelQueuedEntityUnload(player);
                    game.itemQueue().unloaded(player);
                    game.entityUnloaded(player);
                });
                try {
                    destination.attach(player);
                } catch (RuntimeException failure) {
                    SkyWars2.LOGGER.error("Room admission failed, restoring player to hub", failure);
                    destination.detach(player);
                    rooms[HUB].attach(player);
                }
            } finally {
                transferring.remove(id);
            }
        }
    }
}
