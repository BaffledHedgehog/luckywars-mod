package me.skywars2.game;

import me.skywars2.SkyWars2;
import me.skywars2.game.gui.OriginalGuiDesign;
import me.skywars2.game.gui.loadouts.VanillaKitSelections;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Drive the actual Shift charge and terrain dispatcher on a disconnected ridge. */
public final class ZeroFieldChecks {
    private ZeroFieldChecks() {}
    private static Run running;

    private static void require(boolean valid, String why) {
        if (!valid) throw new IllegalStateException("Zero Field: " + why);
    }

    public static void start(GameController game) {
        require(running == null, "exclusive fixture");
        var fixture = new Run(game);
        try {
            fixture.init();
            running = fixture;
        } catch (RuntimeException | Error failure) {
            fixture.close();
            throw failure;
        }
        SkyWars2.LOGGER.info("[check] START zero-field");
    }

    public static void tick(GameController game) {
        var fixture = running;
        if (fixture == null) return;
        try {
            if (!fixture.step()) return;
            running = null;
            fixture.close();
            SkyWars2.LOGGER.info("[check] PASS zero-field (menus, charge, materials, contacts, frost immunity)");
        } catch (RuntimeException | Error failure) {
            running = null;
            try { fixture.close(); } catch (Throwable cleanup) { failure.addSuppressed(cleanup); }
            SkyWars2.LOGGER.error("[check] FAIL zero-field", failure);
        }
    }

    private static final class Run implements AutoCloseable {
        final GameController game;
        final ChefChecks.Fixture f;
        final BlockPos origin;
        final int originalFreeze;
        RegenerationBeltChecks.ScheduledClient client, audience;
        LivingEntity victim;
        int start, peakCold;
        boolean closed;

        Run(GameController game) {
            this.game = game;
            f = new ChefChecks.Fixture(game);
            origin = f.center.above(3);
            originalFreeze = f.owner.getTicksFrozen();
        }

        void init() {
            f.init();
            client = new RegenerationBeltChecks.ScheduledClient(game, f.owner);
            audience = new RegenerationBeltChecks.ScheduledClient(game, f.other);
            game.items().expansionSkill().clear(f.owner);
            game.config().ranked = game.config().lbcSkills = game.config().vanillaSkills = true;
            var profile = game.players().get(f.owner.getUUID());
            profile.lbcSkill = 38;
            profile.skill = 14;
            require(VanillaKitSelections.migratedSkill(profile.lbcSkill) == profile.lbcSkill
                    && VanillaKitSelections.migratedKit(0, profile.lbcSkill) == 0,
                    "saved Zero Field cannot become the retired donkey selection");
            var ordinary = OriginalGuiDesign.button(f.owner, "swrg", 4000, 13, profile, game.config());
            var special = OriginalGuiDesign.button(f.owner, "lbc", 10100, 9, profile, game.config());
            require(ordinary.is(Items.POWDER_SNOW_BUCKET) && ordinary.get(DataComponents.LORE).lines().size() == 3,
                    "ordinary skill icon, description and statistics");
            require(special.is(Items.BLUE_ICE) && special.get(DataComponents.LORE).lines().size() == 7,
                    "super skill icon, description and statistics");
            require(game.events().frostImmune(f.owner), "ordinary skill selected");
            f.owner.setTicksFrozen(50);
            game.items().frost().addCold(f.owner, f.other, 20);
            require(f.owner.getTicksFrozen() == 0 && game.items().frost().cold(f.owner) == 0,
                    "native and custom cold rejected");

            f.block(origin, Blocks.DIRT);
            f.block(origin.east(), Blocks.STONE);
            f.block(origin.east(2), Blocks.COBBLESTONE);
            f.block(origin.east(3), Blocks.OBSIDIAN);
            var water = origin.east(4);
            for (var pos : new BlockPos[]{water.east(), water.north(), water.south(), water.below()})
                f.block(pos, Blocks.SNOW_BLOCK);
            f.block(water, Blocks.WATER);
            f.block(origin.west(2), Blocks.STONE);
            f.move(f.owner, f.at.add(0, 4, 0));
            victim = f.cow(f.at.add(1.5, 4, 0));
            f.owner.setShiftKeyDown(true);
            start = game.server().getTickCount();
        }

        boolean step() {
            var level = f.owner.level();
            var skill = game.items().expansionSkill();
            int elapsed = game.server().getTickCount() - start;
            require(elapsed < 120, "bounded charge and terrain work, score=" + skill.score(f.owner));
            peakCold = Math.max(peakCold, game.items().frost().cold(victim));
            if (elapsed < 59) require(level.getBlockState(origin).is(Blocks.DIRT), "no premature charge");
            if (skill.score(f.owner) < 60 || skill.active(f.owner)) return false;
            require(level.getBlockState(origin).is(Blocks.SNOW_BLOCK)
                    && level.getBlockState(origin.east()).is(Blocks.ICE)
                    && level.getBlockState(origin.east(2)).is(Blocks.PACKED_ICE)
                    && level.getBlockState(origin.east(3)).is(Blocks.BLUE_ICE)
                    && level.getBlockState(origin.east(4)).is(Blocks.POWDER_SNOW), "hardness and liquid tiers");
            require(level.getBlockState(origin.west(2)).is(Blocks.STONE), "air breaks traversal");
            require(victim.getHealth() == 10 && peakCold == 20, "single contact over two cells");
            require(f.owner.getHealth() == 20 && game.items().frost().cold(f.owner) == 0,
                    "immune owner takes no freeze damage or stacks");
            return true;
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            game.items().expansionSkill().clear(f.owner);
            if (victim != null) game.items().frost().clear(victim);
            if (client != null) client.close();
            if (audience != null) audience.close();
            f.close();
            f.owner.setTicksFrozen(originalFreeze);
        }
    }
}
