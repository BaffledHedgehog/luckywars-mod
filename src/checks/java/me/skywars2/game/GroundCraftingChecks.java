package me.skywars2.game;

import java.util.List;
import java.util.Objects;
import me.skywars2.SkyWars2;
import me.skywars2.game.items.armor.LbcNyauwuCrafting;
import me.skywars2.game.items.tools.LbcCraftingRecipe;
import me.skywars2.game.items.wands.LbcWands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class GroundCraftingChecks {
    private static void require(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }

    private static ItemEntity drop(GameController game,LbcNyauwuCrafting service,Vec3 at,ItemStack stack){
        var level=game.maps().level();
        var item=new ItemEntity(level,at.x,at.y,at.z,stack);
        game.items().markCurrentItemEpoch(item);
        require(level.addFreshEntity(item),"spawn ingredient");
        service.loaded(item);
        return item;
    }

    static void run(GameController game){
        var owner=Objects.requireNonNull(game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha")));
        var level=game.maps().level();
        var at=owner.position().add(0,30,0);
        var box=new AABB(at,at).inflate(2);
        var service=new LbcNyauwuCrafting(game);
        require(level.getEntitiesOfClass(ItemEntity.class,box).isEmpty(),"occupied ground-crafting fixture");
        try{
            var first=drop(game,service,at,new ItemStack(LbcWands.ACADEMY_AIR,2));
            var second=drop(game,service,at.add(1.1,0,0),new ItemStack(LbcWands.EXOPERSO));
            var input=CraftingInput.of(2,1,List.of(second.getItem(),first.getItem()));
            var recipe=LbcCraftingRecipe.Kind.EXASPERATO.recipe;
            require(recipe.matches(input,level)&&recipe.assemble(input).is(LbcWands.EXASPERATO),"grid recipe");
            for(int i=0;i<20;i++)service.tick();
            require(second.isAlive()&&first.getItem().getCount()==2,"outside radius");
            second.setPos(at.add(.5,0,0));
            for(int i=0;i<19;i++)service.tick();
            require(second.isAlive(),"ground cadence");
            service.tick();
            require(first.isAlive()&&first.getItem().getCount()==1&&second.isRemoved(),"consume exactly one each");
            var items=level.getEntitiesOfClass(ItemEntity.class,box);
            require(items.size()==2&&items.stream().anyMatch(i->i.getItem().is(LbcWands.EXASPERATO)),"ground result");
            items.forEach(ItemEntity::discard);

            var curse=new ItemStack(Items.PAPER);
            var tag=new CompoundTag();
            tag.putInt("void_curse",1);
            curse.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
            var neutral=drop(game,service,at,new ItemStack(LbcWands.NEUTRAL));
            var donor=drop(game,service,at,curse);
            for(int i=0;i<20;i++)service.tick();
            items=level.getEntitiesOfClass(ItemEntity.class,box);
            require(neutral.isRemoved()&&donor.isRemoved()&&items.size()==2
                    &&items.stream().anyMatch(i->i.getItem().is(LbcWands.RUBY_WAND)),"neutral result and byproduct");
            SkyWars2.LOGGER.info("[check] PASS ground-crafting grid, distance, cadence, stacks, neutral byproduct");
        }finally{
            level.getEntitiesOfClass(ItemEntity.class,box).forEach(ItemEntity::discard);
            service.stop();
        }
    }
}
