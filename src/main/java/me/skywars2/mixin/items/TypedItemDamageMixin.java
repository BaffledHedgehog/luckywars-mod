package me.skywars2.mixin.items;

import me.skywars2.game.items.ItemData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Legacy type markers protect the actual server stack, including Polymer items. */
@Mixin(ItemEntity.class)
public abstract class TypedItemDamageMixin {
    @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void skywars2$protectTypedStack(ServerLevel level, DamageSource source, float amount,
                                          CallbackInfoReturnable<Boolean> cir) {
        if (source.is(DamageTypes.FELL_OUT_OF_WORLD)) return;
        if(me.skywars2.game.items.weapons.ranged.LbcGroundCrossbowCrafts.hurt((ItemEntity)(Object)this,source)){
            cir.setReturnValue(false);return;
        }
        // Numeric artifact types and string clock types share presence semantics.
        // Read on damage so replacement, merging and loading need no cached entity flag.
        // Sun heat can contact thousands of persistent drops every tick; scalar reads
        // must not copy their entire component (including nested inventories).
        var stack=((ItemEntity)(Object)this).getItem();
        if(ItemData.contains(stack,"type")||ItemData.intValue(stack,"transformable",0)==1)cir.setReturnValue(false);
    }
}
