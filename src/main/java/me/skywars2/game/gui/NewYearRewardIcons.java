package me.skywars2.game.gui;

import java.util.List;
import me.skywars2.game.players.NewYearDrops;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

/** Projections of owned copies/catalog entries; never creates a reward. */
public final class NewYearRewardIcons {
    private NewYearRewardIcons() {}
    public static ItemStack drop(ServerPlayer player,NewYearDrops.Drop drop) {
        if(NewYearDrops.ARTIFACT.equals(drop.kind()))return SantofactIcons.artifact(player,drop);
        return entry(drop.kind(),drop.quality(),1);
    }
    public static ItemStack entry(String kind,double quality,long count) {
        var stack=new ItemStack(NewYearDrops.GIFT_CAGE.equals(kind)?Items.CHEST:Items.PAPER);
        stack.set(DataComponents.CUSTOM_NAME,name(kind).withStyle(s->s.withColor(ChatFormatting.GOLD).withItalic(false)));
        if(NewYearDrops.GIFT_CAGE.equals(kind))stack.set(DataComponents.ITEM_MODEL,net.minecraft.resources.Identifier.parse("skywars2:new_year_gift_cage"));
        stack.set(DataComponents.LORE,new ItemLore(List.of(
                Component.translatable("skywars2.santofact.quality",SantofactIcons.number(quality)).withStyle(s->s.withColor(ChatFormatting.GOLD).withItalic(false)),
                Component.translatableWithFallback("skywars2.new_year.copy_count","Copies: %s",count).withStyle(s->s.withColor(ChatFormatting.GRAY).withItalic(false)))));
        return stack;
    }
    public static net.minecraft.network.chat.MutableComponent name(String kind) {
        return switch(kind) {
            case NewYearDrops.GIFT_CAGE -> Component.translatableWithFallback("skywars2.new_year.gift_cage.name","New Year Present");
            case NewYearDrops.REQUEST -> Component.translatableWithFallback("skywars2.new_year.request.name","New Year Drop Request");
            default -> throw new IllegalArgumentException("Unknown fixed seasonal item");
        };
    }
    public static ItemStack cageMenu(ServerPlayer player,me.skywars2.game.players.PlayerStore.Profile profile) {
        long count=NewYearDrops.count(profile,NewYearDrops.GIFT_CAGE);
        if(count>0) {
            var stack=entry(NewYearDrops.GIFT_CAGE,500,count);stack.setCount((int)Math.min(64,count));
            return stack;
        }
        var stack=new ItemStack(Items.REPEATING_COMMAND_BLOCK);
        stack.set(DataComponents.ITEM_MODEL,net.minecraft.resources.Identifier.parse("lbc:locked_case"));
        OriginalGuiDesign.applySourceModifierText(stack,"swrg:locked_kit_default",player,profile,null);
        stack.set(DataComponents.LORE,new ItemLore(List.of(Component.translatableWithFallback("skywars2.new_year.from_santa","Found in Santa's Crate")
                .withStyle(s->s.withColor(ChatFormatting.RED).withItalic(false)))));
        return stack;
    }
}
