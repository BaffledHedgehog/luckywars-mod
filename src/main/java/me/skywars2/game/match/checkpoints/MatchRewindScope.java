package me.skywars2.game.match.checkpoints;

import me.skywars2.game.GameController;
import me.skywars2.game.match.rooms.RoomHost;
import net.minecraft.world.TickRateManager;
import net.minecraft.server.level.ServerLevel;

/** Only synchronous restore owners see a frozen simulation. The server tick
 * manager, its packets and games on the same thread remain untouched. */
public final class MatchRewindScope {
    private static final ScopedValue<GameController> ACTIVE = ScopedValue.newInstance();
    private MatchRewindScope() {}

    public static boolean frozen(TickRateManager manager) {
        if (!ACTIVE.isBound()) return false;
        var game = ACTIVE.get();
        return manager == game.server().tickRateManager() && RoomHost.current(game) == game;
    }

    static void run(GameController game, Runnable restore) {
        if (!RoomHost.enabled()) restore.run();
        else ScopedValue.where(ACTIVE, game).run(restore);
    }

    /** A match owns the full terrain, entities, POI, timers and random state
     * only in its home and Imprinted. Shared block writes have a separate journal. */
    public static boolean ownsBody(GameController game, net.minecraft.world.entity.Entity entity) {
        return entity.level() instanceof ServerLevel level && RoomHost.privateLevel(game, level);
    }

    public static Iterable<ServerLevel> worlds(GameController game) {
        if (!RoomHost.enabled()) return game.levels();
        return java.util.List.of(game.maps().level(), game.maps().mirror());
    }
}
