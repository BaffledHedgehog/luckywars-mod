package me.skywars2.game.entities.bots;

import java.util.List;
import me.skywars2.game.GameController;
import me.skywars2.mixin.players.PlayerCheckpointAccess;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;

/** Move the playable body only. Never load a fake player's UUID, profile or saved NBT into a client. */
public final class BotPossession {
    private BotPossession() {}

    public static void transfer(GameController game, ServerPlayer player, ServerPlayer bot) {
        var owned = game.items().ownedEffects().checkpoint(bot);
        for (var effect : bot.getActiveEffects()) player.forceAddEffect(new MobEffectInstance(effect), null);
        game.items().ownedEffects().restoreCheckpoint(player, owned);
        player.getAttributes().assignAllValues(bot.getAttributes());
        player.setHealth(bot.getHealth());
        player.setAbsorptionAmount(bot.getAbsorptionAmount());
        player.getFoodData().setFoodLevel(bot.getFoodData().getFoodLevel());
        player.getFoodData().setSaturation(bot.getFoodData().getSaturationLevel());
        player.totalExperience = bot.totalExperience;
        player.experienceLevel = bot.experienceLevel;
        player.experienceProgress = bot.experienceProgress;
        player.setAirSupply(bot.getAirSupply());
        player.setRemainingFireTicks(bot.getRemainingFireTicks());
        player.setTicksFrozen(bot.getTicksFrozen());
        player.fallDistance = bot.fallDistance;
        player.damageCooldownTime = bot.damageCooldownTime;
        player.setDeltaMovement(bot.getDeltaMovement());
        player.connection.send(new ClientboundSetEntityMotionPacket(player));
        move(bot.getInventory(), player.getInventory());
        move(bot.getEnderChestInventory(), player.getEnderChestInventory());
        player.getInventory().setSelectedSlot(bot.getInventory().getSelectedSlot());
        player.connection.send(new ClientboundSetHeldSlotPacket(player.getInventory().getSelectedSlot()));
        var from = (PlayerCheckpointAccess.Cooldowns)bot.getCooldowns();
        var to = (PlayerCheckpointAccess.Cooldowns)player.getCooldowns();
        for (var group : List.copyOf(to.skywars2$cooldowns().keySet())) player.getCooldowns().removeCooldown(group);
        from.skywars2$cooldowns().forEach((group, value) -> {
            int remaining = ((PlayerCheckpointAccess.Cooldown)value).skywars2$end() - from.skywars2$tick();
            if (remaining > 0) player.getCooldowns().addCooldown(group, remaining);
        });
        game.items().mana().loaded(player);
        game.items().mana().inventoryChanged(player);
        player.resetSentInfo();
        player.inventoryMenu.sendAllDataToRemote();
    }

    private static void move(Container from, Container to) {
        for (int i = 0; i < from.getContainerSize(); i++) to.setItem(i, from.removeItemNoUpdate(i));
        from.setChanged();
        to.setChanged();
    }
}
