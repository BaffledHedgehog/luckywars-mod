package me.skywars2.mixin.entities;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTickList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/** The native copy-on-write iterator swaps the old active map into passive.
 * Vanilla only clears it on a later mutation during iteration. A sleeping
 * arena may never have one. Release those references once iteration ends.
 */
@Mixin(EntityTickList.class)
public abstract class EntityTickScratchMixin {
    @Shadow private Int2ObjectMap<Entity> passive;
    @Shadow private Int2ObjectMap<Entity> iterated;

    @Inject(method = "forEach", at = @At("RETURN"))
    private void skywars2$releaseSnapshot(Consumer<Entity> tick, CallbackInfo info) {
        if (iterated == null && !passive.isEmpty()) passive.clear();
    }
}
