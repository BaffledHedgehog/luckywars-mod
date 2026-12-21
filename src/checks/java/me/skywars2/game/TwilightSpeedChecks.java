package me.skywars2.game;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import me.skywars2.SkyWars2;
import me.skywars2.game.effects.LbcReactiveDefense;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.Display.ItemDisplay;
import net.minecraft.world.phys.Vec3;

/** Real horse physics against the legacy one-unit Motion rewrite every two ticks. */
final class TwilightSpeedChecks implements AutoCloseable {
    private static TwilightSpeedChecks running;
    private final GameController game;
    private final WoolBucketChecks.Fixture base;
    private final List<net.minecraft.world.entity.Entity> owned = new ArrayList<>();
    private final JsonArray measurements = new JsonArray();
    private Horse legacy, current;
    private Vec3 direction, legacyStart, currentStart;
    private int axis, ticks;

    private TwilightSpeedChecks(GameController game) {
        this.game = game;
        base = new WoolBucketChecks.Fixture(game, false);
        base.prepareParticipants();
        begin();
    }

    static void start(GameController game) {
        if (running != null) throw new IllegalStateException("Twilight speed fixture already active");
        running = new TwilightSpeedChecks(game);
    }

    static void tick(GameController game) {
        if (running == null || running.game != game) return;
        var scene = running;
        try {
            if (!scene.step()) return;
            running = null;
            scene.close();
            SkyWars2.LOGGER.info("[check] PASS twilight-speed (native upward/horizontal movement versus replayed two-tick legacy Motion)");
        } catch (Throwable failure) {
            running = null;
            try { scene.close(); } catch (Throwable cleanup) { failure.addSuppressed(cleanup); }
            SkyWars2.LOGGER.error("[check] FAIL twilight-speed", failure);
        }
    }

    private void begin() {
        base.owner().stopRiding();
        game.items().reactiveTrinkets().defense().stop();
        direction = axis == 0 ? new Vec3(0, 1, 0) : new Vec3(0, 0, 1);
        base.owner().setYRot(0);
        base.owner().setXRot(axis == 0 ? -90 : 0);
        base.owner().setOnGround(false);
        base.owner().fallDistance = 20;
        game.items().reactiveTrinkets().defense().fall(base.owner(), 99, -150);
        current = (Horse) game.items().reactiveTrinkets().defense().snapshot().stream()
                .filter(LbcReactiveDefense.BodyView::horse).findFirst().orElseThrow().body();
        legacy = new Horse(EntityTypes.HORSE, base.level());
        legacy.setAge(-10000);
        legacy.setTamed(true);
        legacy.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, -1, 0, false, false));
        legacy.setPos(current.position().add(4, 0, 0));
        legacy.setDeltaMovement(direction);
        game.items().markCurrentItemEpoch(legacy);
        require(base.level().addFreshEntity(legacy), "native reference horse admitted");
        owned.add(legacy);
        // Same server authority as the mod: no fake client walking prediction.
        var seat = new ItemDisplay(EntityTypes.ITEM_DISPLAY, base.level());
        seat.setPos(legacy.position());
        game.items().markCurrentItemEpoch(seat);
        require(base.level().addFreshEntity(seat) && seat.startRiding(legacy, true, false), "reference passenger seat admitted");
        owned.add(seat);
        ticks = 0;
    }

    private boolean step() throws Exception {
        base.client().acknowledge();
        require(!current.isRemoved() && !legacy.isRemoved(), "both native horses remain alive");
        ++ticks;
        if ((ticks & 1) == 0) legacy.setDeltaMovement(direction);
        if (ticks == 4) { legacyStart = legacy.position(); currentStart = current.position(); }
        if (ticks < 24) return false;
        double before = legacy.position().subtract(legacyStart).dot(direction);
        double after = current.position().subtract(currentStart).dot(direction);
        require(before > 1 && after > 1, "both horses actually moved in the measured direction");
        var row = new JsonObject();
        row.addProperty("axis", axis == 0 ? "up" : "horizontal");
        row.addProperty("ticks", 20);
        row.addProperty("legacyBlocks", before);
        row.addProperty("modBlocks", after);
        row.addProperty("ratio", after / before);
        measurements.add(row);
        SkyWars2.LOGGER.info("Twilight speed comparison: {}", row);
        if (Boolean.getBoolean("skywars2.check.twilight.requireParity"))
            require(after >= before * .98 && after <= before * 1.02, "legacy speed parity within two percent");
        for (var entity : owned) entity.discard();
        owned.clear();
        if (++axis < 2) { begin(); return false; }
        String output = System.getProperty("skywars2.check.twilight.output");
        if (output != null) Files.writeString(Path.of(output), measurements.toString());
        return true;
    }

    @Override public void close() {
        base.owner().stopRiding();
        game.items().reactiveTrinkets().defense().stop();
        for (var entity : owned) entity.discard();
        base.close();
    }
    private static void require(boolean value, String reason) {
        if (!value) throw new IllegalStateException(reason);
    }
}
