package me.skywars2.media.client.mixin;

import me.skywars2.media.client.ClientTabSpacing;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(PlayerTabOverlay.class)
public abstract class TabSpacingMixin {
    // Pinned26.3: body background, player Y stride and footer origin. Head widths,
    // header/footer line heights and score/heart sprite sizes keep their native values.
    @ModifyConstant(method="extractRenderState",constant={@Constant(intValue=9,ordinal=3),
            @Constant(intValue=9,ordinal=4),@Constant(intValue=9,ordinal=6)},require=3,allow=3)
    private int skywars2$nameFrameRows(int vanilla){return ClientTabSpacing.stride(vanilla);}
    // Double-height rows need earlier columns on a short/scaled GUI, keeping the footer visible.
    @ModifyConstant(method="extractRenderState",constant=@Constant(intValue=20),require=1,allow=1)
    private int skywars2$fitTabRows(int vanilla){return ClientTabSpacing.maxRows(vanilla);}
}
