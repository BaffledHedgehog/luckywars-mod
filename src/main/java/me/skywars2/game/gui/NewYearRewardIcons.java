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
        var stack=new ItemStack(switch(kind) {
            case NewYearDrops.GIFT_CAGE -> Items.CHEST;
            case NewYearDrops.LEDALITY -> Items.ICE;
            case NewYearDrops.DEATH_STON -> Items.END_ROD;
            case NewYearDrops.DEATH_ANVIL -> Items.BOWL;
            default -> Items.PAPER;
        });
        stack.set(DataComponents.CUSTOM_NAME,name(kind).withStyle(s->s.withColor(quality>=500?ChatFormatting.GOLD:quality>=200?ChatFormatting.LIGHT_PURPLE:quality>=100?ChatFormatting.AQUA:ChatFormatting.WHITE).withItalic(false)));
        stack.set(DataComponents.ITEM_MODEL,net.minecraft.resources.Identifier.parse(model(kind)));
        var lore=new java.util.ArrayList<Component>();
        lore.add(Component.translatableWithFallback("skywars2.new_year.quality","Quality: %s",SantofactIcons.number(quality)).withStyle(s->s.withColor(ChatFormatting.GOLD).withItalic(false)));
        if(!NewYearDrops.REQUEST.equals(kind))lore.add(Component.translatableWithFallback("skywars2.new_year.copy_count","Copies: %s",count).withStyle(s->s.withColor(ChatFormatting.GRAY).withItalic(false)));
        stack.set(DataComponents.LORE,new ItemLore(lore));
        return stack;
    }
    public static String model(String kind){
        return switch(kind) {
            case NewYearDrops.GIFT_CAGE -> "skywars2:new_year_gift_cage";
            case NewYearDrops.LEDALITY -> "skywars2:new_year_ledality";
            case NewYearDrops.REQUEST -> "skywars2:new_year_request";
            case NewYearDrops.DEATH_STON -> "minecraft:end_rod";
            case NewYearDrops.DEATH_ANVIL -> "minecraft:bowl";
            default -> "skywars2:"+kind;
        };
    }
    public static int iconIndex(String kind){for(int i=0;i<NewYearDrops.fixedOutputs().size();i++)if(NewYearDrops.fixedOutputs().get(i).kind().equals(kind))return i;throw new IllegalArgumentException("Unknown icon");}
    public static net.minecraft.network.chat.MutableComponent name(String kind) {
        return switch(kind) {
            case NewYearDrops.GIFT_CAGE -> Component.translatableWithFallback("skywars2.new_year.gift_cage.name","New Year Present");
            case NewYearDrops.REQUEST -> Component.translatableWithFallback("skywars2.new_year.request.name","New Year Drop Request");
            case NewYearDrops.LEDALITY -> Component.translatableWithFallback("skywars2.new_year.ledality.name","Ledality");
            case NewYearDrops.DEATH_STON -> Component.translatableWithFallback("skywars2.new_year.death_ston.name","Fucked in the Ass");
            case NewYearDrops.DEATH_ANVIL -> Component.translatableWithFallback("skywars2.new_year.death_anvil.name","Cooking Pot");
            default -> {
                int id=NewYearDrops.frameId(kind);if(id==0)throw new IllegalArgumentException("Unknown fixed seasonal item");
                yield me.skywars2.game.gui.hud.NameFrames.title(id).copy();
            }
        };
    }
    public static ItemStack cageMenu(ServerPlayer player,me.skywars2.game.players.PlayerStore.Profile profile) {
        return menu(player,profile,NewYearDrops.GIFT_CAGE);
    }
    public static ItemStack menu(ServerPlayer player,me.skywars2.game.players.PlayerStore.Profile profile,String kind) {
        long count=NewYearDrops.count(profile,kind);
        if(count>0) {
            var stack=entry(kind,NewYearDrops.entry(kind).quality(),count);stack.setCount((int)Math.min(64,count));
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
