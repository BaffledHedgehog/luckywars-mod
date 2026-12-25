package me.skywars2.game.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    public static String number(double value) { return String.format(Locale.ROOT,"%.4g",value); }
    public static ItemStack artifact(NewYearDrops.Drop drop) {
        Santofact artifact = drop.artifact();
        var stack = new ItemStack(Items.AMETHYST_SHARD);
        stack.set(DataComponents.ITEM_MODEL, Identifier.parse("lbc:santofact_"+artifact.form()));
        stack.set(DataComponents.CUSTOM_MODEL_DATA,
                new CustomModelData(List.of(),List.of(),List.of(),List.of(artifact.color())));
        stack.set(DataComponents.CUSTOM_NAME,Component.translatable("skywars2.santofact.name").withStyle(ChatFormatting.LIGHT_PURPLE));
        var lore = new ArrayList<Component>();
        lore.add(Component.translatable("skywars2.santofact.quality",number(artifact.quality())).withStyle(ChatFormatting.GOLD));
        for(var effect:artifact.effects()) {
            var trait=effect.trait();
            Component label;
            if(trait.resource().isEmpty()) label=Component.translatable(BuiltInRegistries.ATTRIBUTE
                    .get(Identifier.parse(trait.attribute())).orElseThrow().value().getDescriptionId());
            else label=switch(trait.resource()) {
                case "mana" -> Component.translatable("skywars2.santofact.stat.mana");
                case "maximum" -> Component.translatable("skywars2.santofact.stat.maximum_mana");
                case "regeneration" -> Component.translatable("skywars2.santofact.stat.mana_regeneration");
                default -> throw new IllegalStateException("Unknown artifact resource");
            };
            double amount=effect.amount();
            if(!trait.resource().isEmpty())amount=me.skywars2.game.skills.levelups.SantofactEffects.resourceAmount(amount);
            boolean percent=!trait.operation().equals("add_value");
            String delta=(amount>=0?"+":"")+number(percent?amount*100:amount)+(percent?"%":"");
            lore.add(Component.translatable("skywars2.santofact.effect",label,delta)
                    .withStyle(effect.polarity()>0?ChatFormatting.GREEN:ChatFormatting.RED));
        }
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
