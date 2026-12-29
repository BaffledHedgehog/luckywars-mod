package me.skywars2.game;

import java.util.Objects;
import me.skywars2.SkyWars2;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;

/** Exercise the loaded data pack through the same tick criterion as ServerPlayer. */
final class HylianAdvancementChecks {
    private static ItemStack shield(int transformable) {
        var data = new CompoundTag();
        data.putInt("hylianshield", 1);
        data.putInt("shield", 1);
        data.putInt("transformable", transformable);
        var stack = new ItemStack(Items.SHIELD);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return stack;
    }

    static void run(GameController game) {
        var award = Objects.requireNonNull(game.server().getAdvancements().get(
                Identifier.parse("lbc:true_advancements/shields/hylian")));
        try (var f = new WoolBucketChecks.Fixture(game, false)) {
            f.prepareParticipants();
            var player = f.owner;
            var progress = player.getAdvancements();
            boolean initial = progress.getOrStartProgress(award).isDone();
            var originalMode = player.gameMode();
            try {
                for (var mode : new GameType[]{GameType.SURVIVAL, GameType.CREATIVE, GameType.ADVENTURE, GameType.SPECTATOR}) {
                    player.setGameMode(mode);
                    if (player.gameMode() != mode) throw new IllegalStateException("Game mode " + mode);
                    for (int mask = 0; mask <= 4; mask++) {
                        progress.revoke(award, "requirement");
                        player.setItemInHand(InteractionHand.MAIN_HAND, (mask & 1) != 0 || mask == 4 ? shield(1) : ItemStack.EMPTY);
                        player.setItemInHand(InteractionHand.OFF_HAND, mask == 4 ? shield(0) : (mask & 2) != 0 ? shield(1) : ItemStack.EMPTY);
                        CriteriaTriggers.TICK.trigger(player);
                        if (progress.getOrStartProgress(award).isDone() != (mask == 3 && mode != GameType.SPECTATOR))
                            throw new IllegalStateException("Hylian criterion " + mode + " hands=" + mask);
                    }
                }
            } finally {
                player.setGameMode(originalMode);
                if (initial) progress.award(award, "requirement");
                else progress.revoke(award, "requirement");
            }
        }
        SkyWars2.LOGGER.info("[check] PASS hylian-advancement (20 tick-trigger cases, both hands, tags and four modes)");
    }
}
