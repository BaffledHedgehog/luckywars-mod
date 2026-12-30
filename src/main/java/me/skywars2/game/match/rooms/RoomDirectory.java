package me.skywars2.game.match.rooms;

import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;

/** A room can be viewed while running, but quick play only admits lobby members. */
public final class RoomDirectory {
    public static final int HUB = 0;
    public static final int GAMES = 3;

    public enum State { PREPARING, LOBBY, COUNTDOWN, PLAYING, ENDING }

    public record Listing(int number, State state, int online, int alive, int ticks, boolean full) {
        public Listing {
            if (number < 1 || number > GAMES || state == null || online < 0 || alive < 0 || ticks < 0)
                throw new IllegalArgumentException("Invalid match listing");
        }

        public boolean joinable() {
            return state == State.LOBBY && !full;
        }

        public String clock() {
            int seconds = ticks / 20;
            return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
        }
    }

    private RoomDirectory() {}

    /** Prefer a populated lobby. A tie always fills the lower-numbered server first. */
    public static OptionalInt quick(List<Listing> games) {
        Listing best = null;
        for (Listing game : games) {
            if (!game.joinable()) continue;
            if (best == null || game.online > best.online
                    || game.online == best.online && game.number < best.number) best = game;
        }
        return best == null ? OptionalInt.empty() : OptionalInt.of(best.number);
    }
}
