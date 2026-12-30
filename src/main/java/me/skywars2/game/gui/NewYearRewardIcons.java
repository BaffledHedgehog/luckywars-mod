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
    // The catalog's quality labels and New Drop slot palette share these indices.
    static int tier(double quality) {
        return quality>=10000?4:quality>=500?3:quality>=200?2:quality>=100?1:0;
    }
    static ChatFormatting rarityColor(double quality) {
        return switch(tier(quality)) {
            case 0 -> ChatFormatting.AQUA;
            case 1 -> ChatFormatting.GOLD;
            case 2 -> ChatFormatting.LIGHT_PURPLE;
            case 3 -> ChatFormatting.RED;
            default -> ChatFormatting.GOLD;
        };
    }
    public static ItemStack entry(String kind,double quality,long count) {
        var stack=new ItemStack(switch(kind) {
            case NewYearDrops.GIFT_CAGE -> Items.CHEST;
            case NewYearDrops.GINGERBREAD -> Items.COOKIE;
            case NewYearDrops.LEDALITY -> Items.ICE;
            case NewYearDrops.DEATH_STON -> Items.END_ROD;
            case NewYearDrops.DEATH_ANVIL -> Items.BOWL;
            case NewYearDrops.DEATH_BAFLED -> Items.DIRT;
            case NewYearDrops.SPIRAL -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("brown_dye"));
            case NewYearDrops.GOLEM -> Items.SNOWBALL;
            default -> Items.PAPER;
        });
        var color=rarityColor(quality);
        stack.set(DataComponents.CUSTOM_NAME,name(kind).withStyle(s->s.withColor(color).withItalic(false)));
        stack.set(DataComponents.ITEM_MODEL,net.minecraft.resources.Identifier.parse(model(kind)));
        var lore=new java.util.ArrayList<Component>();
        if(NewYearDrops.LEDALITY.equals(kind))lore.add(ledalityLore());
        lore.add(Component.translatableWithFallback("skywars2.new_year.quality","Quality: %s",SantofactIcons.number(quality)).withStyle(s->s.withColor(ChatFormatting.GOLD).withItalic(false)));
        if(!NewYearDrops.REQUEST.equals(kind))lore.add(Component.translatableWithFallback("skywars2.new_year.copy_count","Copies: %s",count).withStyle(s->s.withColor(ChatFormatting.GRAY).withItalic(false)));
        stack.set(DataComponents.LORE,new ItemLore(lore));
        return stack;
    }
    public static String model(String kind){
        return switch(kind) {
            case NewYearDrops.GIFT_CAGE -> "skywars2:new_year_gift_cage";
            case NewYearDrops.LEDALITY -> "skywars2:new_year_ledality";
            case NewYearDrops.REQUEST -> "lbc:lucky_block";
            case NewYearDrops.DEATH_STON -> "minecraft:end_rod";
            case NewYearDrops.DEATH_ANVIL -> "minecraft:bowl";
            case NewYearDrops.DEATH_DISCONNECT -> "skywars2:new_year_disconnect";
            case NewYearDrops.IGOR -> "skywars2:new_year_suffix_30";
            case NewYearDrops.GINGERBREAD -> "lbc:gingerbread";
            case NewYearDrops.DEATH_BAFLED -> "minecraft:dirt";
            case NewYearDrops.SPIRAL -> "minecraft:brown_dye";
            case NewYearDrops.GOLEM -> "lbc:poop_ball";
            case NewYearDrops.FISH -> "skywars2:new_year_suffix_31";
            case NewYearDrops.SOB -> "skywars2:new_year_suffix_32";
            case NewYearDrops.CORRECTION -> "skywars2:new_year_suffix_33";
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
            case NewYearDrops.DEATH_DISCONNECT -> Component.translatableWithFallback("skywars2.new_year.death_disconnect.name","Disconnect");
            case NewYearDrops.IGOR -> Component.translatableWithFallback("skywars2.new_year.suffix_30.name","Scratch Igor");
            case NewYearDrops.GINGERBREAD -> Component.translatableWithFallback("skywars2.new_year.gingerbread.name","Gingerbread");
            case NewYearDrops.DEATH_BAFLED -> Component.translatableWithFallback("skywars2.new_year.death_bafled.name","Казус");
            case NewYearDrops.SPIRAL -> Component.translatableWithFallback("skywars2.new_year.spiral.name","Владислав Сафин Радикович");
            case NewYearDrops.GOLEM -> Component.translatableWithFallback("skywars2.new_year.golem.name","Fucking Golem");
            case NewYearDrops.FISH -> Component.translatableWithFallback("skywars2.new_year.suffix_31.name","Fish");
            case NewYearDrops.SOB -> Component.translatableWithFallback("skywars2.new_year.suffix_32.name","Sob");
            case NewYearDrops.CORRECTION -> Component.translatableWithFallback("skywars2.new_year.suffix_33.name","Correction");
            default -> {
                int id=NewYearDrops.frameId(kind);if(id==0)throw new IllegalArgumentException("Unknown fixed seasonal item");
                yield me.skywars2.game.gui.hud.NameFrames.title(id).copy();
            }
        };
    }
    public static net.minecraft.network.chat.MutableComponent upgraderName(String kind) {
        var title=name(kind);
        return switch(kind) {
            case NewYearDrops.DEATH_STON,NewYearDrops.DEATH_ANVIL,NewYearDrops.DEATH_DISCONNECT,NewYearDrops.DEATH_BAFLED ->
                    Component.translatable("skywars2.upgrader.type.death_sound",title);
            case NewYearDrops.GIFT_CAGE -> Component.translatable("skywars2.upgrader.type.cage",title);
            case NewYearDrops.LEDALITY -> Component.translatable("skywars2.upgrader.type.kill_effect",title);
            case NewYearDrops.REQUEST -> Component.translatable("skywars2.upgrader.type.request");
            case NewYearDrops.IGOR,NewYearDrops.FISH,NewYearDrops.SOB,NewYearDrops.CORRECTION -> Component.translatable("skywars2.upgrader.type.suffix",title);
            case NewYearDrops.GINGERBREAD,NewYearDrops.SPIRAL,NewYearDrops.GOLEM -> Component.translatable("skywars2.upgrader.type.win_effect",title);
            default -> Component.translatable("skywars2.upgrader.type.frame",switch(NewYearDrops.frameId(kind)) {
                case 1 -> Component.translatable("skywars2.upgrader.frame_color.01");
                case 2 -> Component.translatable("skywars2.upgrader.frame_color.02");
                case 3 -> Component.translatable("skywars2.upgrader.frame_color.03");
                case 4 -> Component.translatable("skywars2.upgrader.frame_color.04");
                case 5 -> Component.translatable("skywars2.upgrader.frame_color.05");
                case 6 -> Component.translatable("skywars2.upgrader.frame_color.06");
                case 7 -> Component.translatable("skywars2.upgrader.frame_color.07");
                case 8 -> Component.translatable("skywars2.upgrader.frame_color.08");
                case 9 -> Component.translatable("skywars2.upgrader.frame_color.09");
                case 10 -> Component.translatable("skywars2.upgrader.frame_color.10");
                case 11 -> Component.translatable("skywars2.upgrader.frame_color.11");
                case 12 -> Component.translatable("skywars2.upgrader.frame_color.12");
                case 13 -> Component.translatable("skywars2.upgrader.frame_color.13");
                case 14 -> Component.translatable("skywars2.upgrader.frame_color.14");
                case 15 -> Component.translatable("skywars2.upgrader.frame_color.15");
                case 16 -> Component.translatable("skywars2.upgrader.frame_color.16");
                default -> title;
            });
        };
    }
    private static Component ledalityLore() {
        return Component.translatable("skywars2.new_year.ledality.lore")
                .withStyle(s->s.withColor(ChatFormatting.WHITE).withItalic(false));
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
        var source=Component.translatableWithFallback("skywars2.new_year.from_santa","Found in Santa's Crate")
                .withStyle(s->s.withColor(ChatFormatting.RED).withItalic(false));
        stack.set(DataComponents.LORE,new ItemLore(NewYearDrops.LEDALITY.equals(kind)
                ?List.of(source,ledalityLore()):List.of(source)));
        return stack;
    }
}
