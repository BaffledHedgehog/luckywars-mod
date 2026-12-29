package me.skywars2.game;

import me.skywars2.SkyWars2;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

final class BotPossessionChecks {
    private static void require(boolean value,String reason) {
        if(!value)throw new AssertionError(reason);
    }

    static void run(GameController game) {
        try(var fixture=new CarpetBotChecks.Fixture(game)) {
            var other=game.alivePlayers().getFirst();
            var bot=fixture.create("bot_takeover",other.position());
            game.teamColors().rejoin(bot);
            var team=bot.getTeam();
            var viewer=CarpetBotChecks.connect(game,"TestObserver",bot.level(),bot.clientInformation());
            fixture.actors.add(viewer);
            game.spectators().watch(viewer,other);
            require(game.isObserver(viewer)&&viewer.getCamera()==other,"ordinary player camera");
            game.spectators().detach(viewer);
            require(game.changeRemainingLives(bot,2),"two bot lives");
            bot.getInventory().setSelectedSlot(3);
            bot.getInventory().setItem(3,new ItemStack(Items.DIAMOND,13));
            bot.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
            bot.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));
            bot.getEnderChestInventory().setItem(2,new ItemStack(Items.GOLD_INGOT,7));
            bot.setHealth(71);
            bot.getFoodData().setFoodLevel(13);
            bot.addEffect(new MobEffectInstance(MobEffects.SPEED,177,1));
            game.items().mana().set(bot,1731);
            game.items().mana().score(bot,"levelup_mana_delta").set(200);
            int before=game.alivePlayers().size();
            game.spectators().watch(viewer,bot);
            require(!game.isObserver(viewer)&&game.allowDamage(viewer)&&!game.allowDamage(bot)
                    &&game.alivePlayers().size()==before&&game.lives(viewer.getUUID())==2,"replace one living seat");
            require(viewer.getCamera()==viewer&&viewer.getTeam()==team&&team!=null
                    &&!viewer.getAbilities().invulnerable&&!viewer.getAbilities().flying,"survival with bot team");
            require(viewer.getMainHandItem().getCount()==13&&viewer.getMainHandItem().is(Items.DIAMOND)
                    &&viewer.getOffhandItem().is(Items.SHIELD)&&viewer.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                    &&viewer.getEnderChestInventory().getItem(2).getCount()==7&&bot.getInventory().isEmpty()
                    &&bot.getEnderChestInventory().isEmpty(),"move inventory once");
            require(viewer.getHealth()==71&&viewer.getMaxHealth()==100&&viewer.getFoodData().getFoodLevel()==13
                    &&viewer.hasEffect(MobEffects.SPEED)&&game.items().mana().get(viewer)==1731,"body and mana");
            require(!game.takeOverBot(viewer,bot),"no replay");
            me.skywars2.game.skills.levelups.LbcManaLevelups.clear(game,viewer);
            require(game.items().mana().get(viewer)==1531,"reversible upgrade layer");
        }
        SkyWars2.LOGGER.info("[check] PASS bot-possession");
    }
}
