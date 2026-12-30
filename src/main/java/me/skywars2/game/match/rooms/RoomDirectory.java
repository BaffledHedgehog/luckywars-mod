package me.skywars2.game.match.rooms;

import java.util.Locale;

/** The hub shortcut always targets the persistent first arena. */
public final class RoomDirectory {
    public static final int HUB = 0;
    public static final int QUICK_DESTINATION = 1;
    public static final int GAMES = 3;

    public enum State { PREPARING, LOBBY, COUNTDOWN, PLAYING, ENDING }

    public record Listing(int number, State state, int online, int alive, int ticks, boolean full) {
        public Listing {
            if (number < 1 || number > GAMES || state == null || online < 0 || alive < 0 || ticks < 0)
                throw new IllegalArgumentException("Invalid match listing");
        }

        public String clock() {
            int seconds = ticks / 20;
            return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
        }
    }

    private RoomDirectory() {}
}
