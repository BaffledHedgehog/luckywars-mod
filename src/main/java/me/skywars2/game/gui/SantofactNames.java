package me.skywars2.game.gui;

import me.skywars2.game.skills.levelups.Santofact;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Project the three rolled traits, independent of magnitude, operation and inventory identity. */
final class SantofactNames {
    private SantofactNames(){}

    private record Parts(String start, String end, String penalty){}

    static MutableComponent title(Santofact artifact){
        var effects=artifact.effects();
        var first=parts(effects.get(0).trait().key());
        var second=parts(effects.get(1).trait().key());
        var third=parts(effects.get(2).trait().key());
        var name=Component.translatable("skywars2.santofact.name");
        // Pre-catalogue saves may contain a retired trait such as starting mana.
        if(first==null||second==null||third==null)return name;
        return Component.translatableWithFallback("skywars2.santofact.titled","%s%s %s %s",
                Component.translatable(first.start()),Component.translatable(second.end()),name,
                Component.translatable(third.penalty()));
    }

    private static Parts parts(String key){
        return switch(key){
            case "attack_damage" -> new Parts("skywars2.santofact.word.attack_damage.start",
                    "skywars2.santofact.word.attack_damage.end","skywars2.santofact.word.attack_damage.penalty");
            case "armor" -> new Parts("skywars2.santofact.word.armor.start",
                    "skywars2.santofact.word.armor.end","skywars2.santofact.word.armor.penalty");
            case "armor_toughness" -> new Parts("skywars2.santofact.word.armor_toughness.start",
                    "skywars2.santofact.word.armor_toughness.end","skywars2.santofact.word.armor_toughness.penalty");
            case "jump_strength" -> new Parts("skywars2.santofact.word.jump_strength.start",
                    "skywars2.santofact.word.jump_strength.end","skywars2.santofact.word.jump_strength.penalty");
            case "fall_damage_multiplier" -> new Parts("skywars2.santofact.word.fall_damage_multiplier.start",
                    "skywars2.santofact.word.fall_damage_multiplier.end","skywars2.santofact.word.fall_damage_multiplier.penalty");
            case "movement_speed" -> new Parts("skywars2.santofact.word.movement_speed.start",
                    "skywars2.santofact.word.movement_speed.end","skywars2.santofact.word.movement_speed.penalty");
            case "entity_interaction_range" -> new Parts("skywars2.santofact.word.entity_interaction_range.start",
                    "skywars2.santofact.word.entity_interaction_range.end","skywars2.santofact.word.entity_interaction_range.penalty");
            case "block_interaction_range" -> new Parts("skywars2.santofact.word.block_interaction_range.start",
                    "skywars2.santofact.word.block_interaction_range.end","skywars2.santofact.word.block_interaction_range.penalty");
            case "block_break_speed" -> new Parts("skywars2.santofact.word.block_break_speed.start",
                    "skywars2.santofact.word.block_break_speed.end","skywars2.santofact.word.block_break_speed.penalty");
            case "knockback_resistance" -> new Parts("skywars2.santofact.word.knockback_resistance.start",
                    "skywars2.santofact.word.knockback_resistance.end","skywars2.santofact.word.knockback_resistance.penalty");
            case "max_health" -> new Parts("skywars2.santofact.word.max_health.start",
                    "skywars2.santofact.word.max_health.end","skywars2.santofact.word.max_health.penalty");
            case "step_height" -> new Parts("skywars2.santofact.word.step_height.start",
                    "skywars2.santofact.word.step_height.end","skywars2.santofact.word.step_height.penalty");
            case "attack_knockback" -> new Parts("skywars2.santofact.word.attack_knockback.start",
                    "skywars2.santofact.word.attack_knockback.end","skywars2.santofact.word.attack_knockback.penalty");
            case "attack_speed" -> new Parts("skywars2.santofact.word.attack_speed.start",
                    "skywars2.santofact.word.attack_speed.end","skywars2.santofact.word.attack_speed.penalty");
            case "burning_time" -> new Parts("skywars2.santofact.word.burning_time.start",
                    "skywars2.santofact.word.burning_time.end","skywars2.santofact.word.burning_time.penalty");
            case "explosion_knockback_resistance" -> new Parts("skywars2.santofact.word.explosion_knockback_resistance.start",
                    "skywars2.santofact.word.explosion_knockback_resistance.end","skywars2.santofact.word.explosion_knockback_resistance.penalty");
            case "luck" -> new Parts("skywars2.santofact.word.luck.start",
                    "skywars2.santofact.word.luck.end","skywars2.santofact.word.luck.penalty");
            case "movement_efficiency" -> new Parts("skywars2.santofact.word.movement_efficiency.start",
                    "skywars2.santofact.word.movement_efficiency.end","skywars2.santofact.word.movement_efficiency.penalty");
            case "safe_fall_distance" -> new Parts("skywars2.santofact.word.safe_fall_distance.start",
                    "skywars2.santofact.word.safe_fall_distance.end","skywars2.santofact.word.safe_fall_distance.penalty");
            case "scale" -> new Parts("skywars2.santofact.word.scale.start",
                    "skywars2.santofact.word.scale.end","skywars2.santofact.word.scale.penalty");
            case "sneaking_speed" -> new Parts("skywars2.santofact.word.sneaking_speed.start",
                    "skywars2.santofact.word.sneaking_speed.end","skywars2.santofact.word.sneaking_speed.penalty");
            case "mining_efficiency" -> new Parts("skywars2.santofact.word.mining_efficiency.start",
                    "skywars2.santofact.word.mining_efficiency.end","skywars2.santofact.word.mining_efficiency.penalty");
            case "oxygen_bonus" -> new Parts("skywars2.santofact.word.oxygen_bonus.start",
                    "skywars2.santofact.word.oxygen_bonus.end","skywars2.santofact.word.oxygen_bonus.penalty");
            case "submerged_mining_speed" -> new Parts("skywars2.santofact.word.submerged_mining_speed.start",
                    "skywars2.santofact.word.submerged_mining_speed.end","skywars2.santofact.word.submerged_mining_speed.penalty");
            case "water_movement_efficiency" -> new Parts("skywars2.santofact.word.water_movement_efficiency.start",
                    "skywars2.santofact.word.water_movement_efficiency.end","skywars2.santofact.word.water_movement_efficiency.penalty");
            case "sweeping_damage_ratio" -> new Parts("skywars2.santofact.word.sweeping_damage_ratio.start",
                    "skywars2.santofact.word.sweeping_damage_ratio.end","skywars2.santofact.word.sweeping_damage_ratio.penalty");
            case "gravity" -> new Parts("skywars2.santofact.word.gravity.start",
                    "skywars2.santofact.word.gravity.end","skywars2.santofact.word.gravity.penalty");
            case "friction_modifier" -> new Parts("skywars2.santofact.word.friction_modifier.start",
                    "skywars2.santofact.word.friction_modifier.end","skywars2.santofact.word.friction_modifier.penalty");
            case "maximum_mana" -> new Parts("skywars2.santofact.word.maximum_mana.start",
                    "skywars2.santofact.word.maximum_mana.end","skywars2.santofact.word.maximum_mana.penalty");
            case "mana_regeneration" -> new Parts("skywars2.santofact.word.mana_regeneration.start",
                    "skywars2.santofact.word.mana_regeneration.end","skywars2.santofact.word.mana_regeneration.penalty");
            case "health_regeneration" -> new Parts("skywars2.santofact.word.health_regeneration.start",
                    "skywars2.santofact.word.health_regeneration.end","skywars2.santofact.word.health_regeneration.penalty");
            default -> null;
        };
    }
}
