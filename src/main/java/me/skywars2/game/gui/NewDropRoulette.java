package me.skywars2.game.gui;

import java.util.List;
import java.util.Optional;
import me.skywars2.game.skills.levelups.SantofactMath;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;

/** A projection of the committed result: animation never performs another draw. */
public final class NewDropRoulette {
    public static final Identifier MODEL=Identifier.parse("skywars2:new_drop_roulette");
    public static final int DEGREES=360;
    public static final int TICKS=100;
    private static final int HOLD_TICKS=8;
    private NewDropRoulette() {}

    public record Frame(int sector,int pointer) {}

    // Version 1 journals keep their original 40-tick lifetime after an update.
    public static int duration(int version){return version==1?40:TICKS;}

    public static int sector(double chance){
        return Math.clamp((int)Math.ceil(chance*DEGREES),1,DEGREES-1);
    }

    public static Frame frame(NewDropUpgrader.Pending pending){
        int sector=sector(SantofactMath.chance(pending.inputQuality(),pending.targetQuality()));
        // Stable cosmetic placement, independent of artifact stats and player RNG.
        double unit=.15+.7*((pending.token().hashCode()&0xffff)/65535.0);
        int end=pending.output()!=null?(int)(unit*sector):sector+(int)(unit*(DEGREES-sector));
        int spinTicks=duration(pending.version())-HOLD_TICKS;
        double t=Math.min(1,pending.phase()/(double)(spinTicks-1));
        double eased=1-Math.pow(1-t,3);
        int pointer=(int)Math.round((3*DEGREES+end)*eased)%DEGREES;
        return new Frame(sector,pointer);
    }

    public static ItemBody body(Frame frame){
        var stack=new ItemStack(Items.CLOCK);
        stack.set(DataComponents.ITEM_MODEL,MODEL);
        stack.set(DataComponents.CUSTOM_MODEL_DATA,new CustomModelData(
                List.of((float)frame.sector(),(float)frame.pointer()),List.of(),List.of(),List.of()));
        // This is the roulette canvas, never an output artifact or a header icon.
        return new ItemBody(ItemStackTemplate.fromNonEmptyStack(stack,1),Optional.empty(),false,false,80,80);
    }
}
