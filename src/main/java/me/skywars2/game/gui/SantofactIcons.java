package me.skywars2.game.gui;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.skills.levelups.Santofact;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;

/** Projections only: never generates or reveals an upgrader's future effects. */
public final class SantofactIcons {
    private SantofactIcons() {}
    public static boolean supported(ServerPlayer player, Santofact.Trait trait) {
        return !trait.resource().isEmpty() || BuiltInRegistries.ATTRIBUTE.get(Identifier.parse(trait.attribute()))
                .map(holder -> player.getAttribute(holder) != null).orElse(false);
    }
    private static final MathContext DISPLAY_PRECISION=new MathContext(4,RoundingMode.HALF_UP);
    public static String number(double value) {
        var decimal=BigDecimal.valueOf(value);
        if(value!=Math.rint(value))decimal=decimal.round(DISPLAY_PRECISION);
        return decimal.stripTrailingZeros().toPlainString();
    }
    public static ItemStack collection(ServerPlayer player,boolean available) {
        var stack=new ItemStack(available?Items.AMETHYST_SHARD:Items.REPEATING_COMMAND_BLOCK);
        if(available) {
            stack.set(DataComponents.ITEM_MODEL,Identifier.parse("lbc:santofact_cube"));
            stack.set(DataComponents.CUSTOM_NAME,Component.translatable("skywars2.santofact.collection")
                    .withStyle(style->style.withColor(ChatFormatting.WHITE).withItalic(false)));
            stack.set(DataComponents.LORE,new ItemLore(List.of(Component.translatable("skywars2.santofact.collection_description")
                    .withStyle(style->style.withColor(ChatFormatting.GRAY).withItalic(false)))));
        } else {
            stack.set(DataComponents.ITEM_MODEL,Identifier.parse("lbc:locked_case"));
            // Reuse the ordinary kit's authored lock title, independently of ranked/debug access.
            OriginalGuiDesign.applySourceModifierText(stack,"swrg:locked_kit_default",player,null,null);
            stack.set(DataComponents.LORE,new ItemLore(List.of(Component.translatable("skywars2.santofact.case_source")
                    .withStyle(style->style.withColor(ChatFormatting.RED).withItalic(false)))));
        }
        OriginalGuiDesign.appendPerkStatistics(stack,player,
                me.skywars2.game.gui.loadouts.LbcPerkStatistics.SANTOFACT_CATEGORY,0);
        return stack;
    }
    public static ItemStack artifact(ServerPlayer player,NewYearDrops.Drop drop) {
        var stack=artifact(drop);
        OriginalGuiDesign.appendPerkStatistics(stack,player,
                me.skywars2.game.gui.loadouts.LbcPerkStatistics.santofactCategory(drop.id()),0);
        return stack;
    }
    public static ItemStack artifact(NewYearDrops.Drop drop) {
        Santofact artifact = drop.artifact();
        var stack = new ItemStack(Items.AMETHYST_SHARD);
        stack.set(DataComponents.ITEM_MODEL, Identifier.parse("lbc:santofact_"+artifact.form()));
        stack.set(DataComponents.CUSTOM_MODEL_DATA, artifact.bright()
                ? new CustomModelData(List.of(),List.of(true),List.of(),List.of(artifact.displayColor(),artifact.brightColor()))
                : new CustomModelData(List.of(),List.of(),List.of(),List.of(artifact.displayColor())));
        stack.set(DataComponents.CUSTOM_NAME,SantofactNames.title(artifact)
                .withStyle(style->style.withColor(ChatFormatting.WHITE).withItalic(false)));
        var lore = new ArrayList<Component>();
        for(var effect:artifact.effects()) {
            var trait=effect.trait();
            Component label;
            if(trait.resource().isEmpty()) label=Component.translatable(BuiltInRegistries.ATTRIBUTE
                    .get(Identifier.parse(trait.attribute())).orElseThrow().value().getDescriptionId());
            else label=switch(trait.resource()) {
                case "mana" -> Component.translatable("skywars2.santofact.stat.mana");
                case "maximum" -> Component.translatable("skywars2.santofact.stat.maximum_mana");
                case "regeneration" -> Component.translatable("skywars2.santofact.stat.mana_regeneration");
                case "health_regeneration" -> Component.translatableWithFallback(
                        "skywars2.santofact.stat.health_regeneration","Health regeneration per tick");
                default -> throw new IllegalStateException("Unknown artifact resource");
            };
            double amount=artifact.amount(effect);
            boolean percent=!trait.operation().equals("add_value");
            // Armor tooltips display flat knockback resistance in tenths.
            // Use the same unit for blast resistance, never for a multiplier.
            if(!percent && (trait.attribute().equals("minecraft:knockback_resistance")
                    || trait.attribute().equals("minecraft:explosion_knockback_resistance"))) amount*=10;
            if(!percent && trait.attribute().equals("minecraft:oxygen_bonus")) {
                // Relative to unmodified breathing. Vanilla skips air loss with
                // probability x/(1+x), while signed oxygen spends 1+abs(x) per tick.
                label=Component.translatableWithFallback("skywars2.santofact.stat.air_duration","Underwater breathing");
                if(amount<0)amount=amount/(1-amount);
                percent=true;
            }
            if(!percent&&!trait.resource().isEmpty()&&!trait.resource().equals("health_regeneration"))
                amount=me.skywars2.game.skills.levelups.SantofactEffects.resourceAmount(amount);
            String delta=(amount>=0?"+":"")+number(percent?amount*100:amount)+(percent?"%":"");
            // A client may still have the preceding manual pack loaded. Keep the
            // effect arguments visible even before its new translation is reloaded.
            lore.add(Component.translatableWithFallback("skywars2.santofact.perk_effect","> %s: %s",label,delta)
                    .withStyle(style->style.withColor(ChatFormatting.GRAY).withItalic(false)));
        }
        lore.add(Component.translatable("skywars2.santofact.quality",
                Component.literal(number(artifact.quality())).withStyle(ChatFormatting.YELLOW))
                .withStyle(style->style.withColor(ChatFormatting.GOLD).withItalic(false)));
        stack.set(DataComponents.LORE,new ItemLore(lore));
        return stack;
    }
    public static ItemStack upgrader() {
        return upgrader(false);
    }
    public static ItemStack upgrader(boolean empty) {
        var stack=new ItemStack(Items.HOPPER);
        stack.set(DataComponents.ITEM_MODEL,Identifier.parse("lbc:new_drop"));
        stack.set(DataComponents.CUSTOM_NAME,Component.translatable("skywars2.upgrader.name")
                .withStyle(style -> style.withColor(ChatFormatting.GREEN).withItalic(false)));
        if(empty)stack.set(DataComponents.LORE,new ItemLore(List.of(Component.translatable("skywars2.upgrader.empty")
                .withStyle(style -> style.withColor(ChatFormatting.RED).withItalic(false)))));
        return stack;
    }
}
