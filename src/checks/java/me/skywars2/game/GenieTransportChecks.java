package me.skywars2.game;

import me.skywars2.SkyWars2;

/** Focused native dialog/provider/gift lifecycle, independent of terrain and projectile suites. */
final class GenieTransportChecks {
    private static WoolBucketChecks.Fixture base;
    private static GenieLampScriptChecks lamp;
    private static GameController owner;

    static void start(GameController game) {
        if (lamp != null) throw new IllegalStateException("Genie transport fixture already active");
        owner = game;
        base = new WoolBucketChecks.Fixture(game, false);
        try {
            base.prepareParticipants();
            lamp = new GenieLampScriptChecks(game, base);
            lamp.submit();
        } catch (Throwable failure) {
            close();
            throw failure;
        }
    }

    static void tick(GameController game) {
        if (lamp == null || owner != game) return;
        try {
            if (!lamp.tick()) return;
            close();
            SkyWars2.LOGGER.info("[check] PASS genie-transport (actual lamp packets, concurrent wishes, full game-index attachment encoding, native gift slots, canonical stack placement and cancellation)");
        } catch (Throwable failure) {
            try { close(); } catch (Throwable cleanup) { failure.addSuppressed(cleanup); }
            SkyWars2.LOGGER.error("[check] FAIL genie-transport", failure);
        }
    }

    private static void close() {
        try { if (lamp != null) lamp.close(); }
        finally { lamp = null; try { if (base != null) base.close(); } finally { base = null; owner = null; } }
    }
}
