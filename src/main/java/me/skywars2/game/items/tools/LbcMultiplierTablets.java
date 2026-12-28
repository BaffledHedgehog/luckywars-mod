package me.skywars2.game.items.tools;

import java.util.ArrayList;
import java.util.SplittableRandom;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntUnaryOperator;

import me.skywars2.game.items.ItemData;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** The Paper tablet payload operates on native components, without command/NBT scratch storage. */
public final class LbcMultiplierTablets {
    private static final long PREVIEW_SALT=ThreadLocalRandom.current().nextLong();
    private LbcMultiplierTablets(){}
    public static int kind(ItemStack stack){return ItemData.intValue(stack,"multiply",0);}
    /** Re-checking the same crafting grid must neither reroll the preview nor advance world RNG. */
    public static ItemStack amplified(ItemStack donor,int kind){
        return amplified(donor,kind,bound->{
            // Crafting inputs can copy the stack. The immutable enchantment
            // component is shared by those copies and replaced on a real upgrade.
            var enchantments=donor.getEnchantments();
            long seed=((long)System.identityHashCode(enchantments)<<32)^enchantments.hashCode();
            return new SplittableRandom(PREVIEW_SALT^seed).nextInt(bound);
        });
    }
    /** Shared ground/crafting payload. An empty result is a true no-op and spends no tablet. */
    public static ItemStack amplified(ItemStack donor,int kind,IntUnaryOperator choose){
        var changed=donor.copy();
        if(kind==2){
            var before=donor.getOrDefault(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS,ItemAttributeModifiers.EMPTY);
            var after=doubled(before);if(after.equals(before))return ItemStack.EMPTY;
            changed.set(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS,after);
        }else if(kind==4){
            var before=donor.getOrDefault(net.minecraft.core.component.DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
            var after=quadrupled(before,choose);if(after.equals(before))return ItemStack.EMPTY;
            changed.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS,after);
        }else if(kind!=3)return ItemStack.EMPTY;
        return changed;
    }
    public static ItemAttributeModifiers doubled(ItemAttributeModifiers source){
        var entries=new ArrayList<ItemAttributeModifiers.Entry>(source.modifiers().size());
        for(var entry:source.modifiers()){
            var old=entry.modifier();double amount=old.amount()*2;
            // Keep even extreme externally-authored attributes serializable after amplification.
            if(!Double.isFinite(amount))amount=Math.copySign(Double.MAX_VALUE,amount);
            entries.add(new ItemAttributeModifiers.Entry(entry.attribute(),new AttributeModifier(old.id(),amount,old.operation()),entry.slot(),entry.display()));
        }
        return new ItemAttributeModifiers(entries);
    }
    private static ItemEnchantments quadrupled(ItemEnchantments source,IntUnaryOperator choose){
        int candidates=0;
        for(var entry:source.entrySet())if(entry.getIntValue()<Integer.MAX_VALUE)candidates++;
        if(candidates==0)return source;
        int index=candidates==1?0:choose.applyAsInt(candidates);
        for(var entry:source.entrySet()){
            if(entry.getIntValue()==Integer.MAX_VALUE||index--!=0)continue;
            var changed=new ItemEnchantments.Mutable(source);
            changed.set(entry.getKey(),(int)Math.min(Integer.MAX_VALUE,entry.getIntValue()*4L));
            return changed.toImmutable();
        }
        throw new IllegalArgumentException("Invalid tablet enchantment selection");
    }
}
