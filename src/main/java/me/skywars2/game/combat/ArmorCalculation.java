package me.skywars2.game.combat;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/** Keep vanilla mitigation through the native attribute limits, then taper both bonuses. */
public final class ArmorCalculation {
    private static final float ARMOR_LIMIT=30, TOUGHNESS_LIMIT=20;
    private static final double EXCESS_RATE=.1;
    private ArmorCalculation(){}
    public static boolean needsCustom(float damage,float armor,float toughness){
        return armor<0||toughness<0||armor>ARMOR_LIMIT||toughness>TOUGHNESS_LIMIT
                ||!Float.isFinite(damage)||!Float.isFinite(armor)||!Float.isFinite(toughness);
    }
    // At the limit the next point is worth one tenth, then each doubling adds
    // the same small bonus. Never change the actual stats or their modifiers.
    private static double excess(float value,float limit){
        return value>limit?EXCESS_RATE*Math.log1p(((double)value-limit)/limit):0;
    }
    public static float afterAbsorb(LivingEntity victim,float damage,DamageSource source,float armor,float toughness){
        damage=finite(damage,0);armor=finite(armor,0);toughness=finite(toughness,0);
        // The first twenty negative points are a neutral buffer for either defense attribute.
        armor=defense(armor);toughness=defense(toughness);
        if(toughness>TOUGHNESS_LIMIT)toughness=(float)(TOUGHNESS_LIMIT*(1+excess(toughness,TOUGHNESS_LIMIT)));
        float baselineArmor=Math.min(armor,ARMOR_LIMIT),denominator=2+toughness/4;
        float penetration=denominator==0?(damage==0?0:Math.copySign(Float.POSITIVE_INFINITY,damage)):damage/denominator;
        float realArmor=Math.max(baselineArmor*.2f,Math.min(20,baselineArmor-penetration));
        float fraction=realArmor/25;
        var weapon=source.getWeaponItem();
        if(weapon!=null&&victim.level() instanceof ServerLevel level){
            float modified=EnchantmentHelper.modifyArmorEffectiveness(level,weapon,victim,source,fraction);
            if(!Float.isNaN(modified))fraction=Math.max(0,Math.min(1,modified));
        }
        double result=(double)damage*(1-(double)fraction);
        // Apply excess armor only once, even when the vanilla reduction already reached 80%.
        if(armor>ARMOR_LIMIT)result/=1+excess(armor,ARMOR_LIMIT);
        // Finite negative incoming damage keeps its sign; defense alone cannot turn positive damage into healing.
        if(Double.isNaN(result))return 0;
        return (float)Math.max(-Float.MAX_VALUE,Math.min(Float.MAX_VALUE,result));
    }
    static float defense(float value){return value<0?Math.min(0,value+20):value;}
    private static float finite(float value,float fallback){
        return Float.isNaN(value)?fallback:value==Float.POSITIVE_INFINITY?Float.MAX_VALUE:value==Float.NEGATIVE_INFINITY?-Float.MAX_VALUE:value;
    }
}
