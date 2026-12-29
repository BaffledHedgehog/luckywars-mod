package me.skywars2.game.items.tools;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import me.skywars2.game.GameController;
import me.skywars2.game.entities.LbcDimensionItems;
import me.skywars2.game.items.ItemData;
import me.skywars2.game.items.gadgets.LbcHalloweenWind;
import me.skywars2.game.items.wands.LbcElectro;
import me.skywars2.game.items.wands.LbcTerra;
import me.skywars2.game.items.wands.LbcWands;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;

/** Reuse the tracked one-second ground pass and the same recipes as the 2x2 and 3x3 grids. */
public final class LbcGroundCrafting {
    private LbcGroundCrafting() {}

    // At least one donor of every fusion is an anchor. Some legacy carriers have the
    // donor flag without craftusable, and registered native items can lack both.
    private static final List<String> DONORS=List.of("stair","stteleport","struby","ststone","stfire",
            "stblind","stelectro","stacid","wall","prisma","stterra","neutralmage","true_terra",
            "govnoq","time_stopper","socializm");
    private static boolean catalyst(ItemStack stack){
        if(stack.is(LbcWands.AIR_WAND)||stack.is(LbcWands.ACADEMY_AIR)
                ||stack.is(LbcWands.TELEPORT_WAND)||stack.is(LbcWands.ACADEMY_TELEPORT)
                ||stack.is(LbcWands.RUBY_WAND)||stack.is(LbcWands.ACADEMY_RUBY)
                ||stack.is(LbcWands.STONE_WAND)||stack.is(LbcWands.ACADEMY_STONE)
                ||stack.is(LbcWands.FIRE_WAND)||stack.is(LbcWands.ACADEMY_FIRE)
                ||stack.is(LbcWands.BLIND_WAND)||stack.is(LbcWands.ACADEMY_BLIND)
                ||stack.is(LbcWands.ELECTRO)||stack.is(LbcWands.ACADEMY_ELECTRO)
                ||stack.is(LbcWands.ACID_WAND)||stack.is(LbcWands.ACADEMY_WALL)
                ||stack.is(LbcWands.PRISM)||stack.is(LbcWands.ACADEMY_PRISM)
                ||stack.is(LbcWands.TERRA)||stack.is(LbcWands.ACADEMY_TERRA)
                ||stack.is(LbcWands.NEUTRAL)||stack.is(LbcWands.ACADEMY_NEUTRAL)
                ||stack.is(LbcTerra.TRUE_SWORD)||stack.is(LbcElectro.CYBERKATANA)
                ||LbcHalloweenWind.isMace(stack))return true;
        for(var flag:DONORS)if(ItemData.intValue(stack,flag,0)==1)return true;
        return false;
    }

    private static boolean eligible(GameController game,ItemEntity item){
        return item.isAlive()&&item.getAge()<5999&&!item.getItem().isEmpty()
                &&LbcDimensionItems.crafting(game,item.level())&&!game.items().hasStaleItemEpoch(item)
                &&!game.items().timeStop().stopped((ServerLevel)item.level())
                &&!game.items().timeStop().frozen(item)&&!item.entityTags().contains("time_stopped");
    }

    public static void combine(GameController game,List<ItemEntity> tracked){
        if(tracked.size()<2||game.supernovaMapTransition())return;
        var visited=new HashSet<ItemEntity>();
        for(var first:tracked){
            if(visited.contains(first)||!LbcDimensionItems.custom(first.getItem())||!eligible(game,first)
                    ||!catalyst(first.getItem()))continue;
            // These recipes are shapeless. The reverse order never needs another lookup.
            visited.add(first);
            var level=(ServerLevel)first.level();
            var nearby=level.getEntitiesOfClass(ItemEntity.class,first.getBoundingBox().inflate(1),other->
                    !visited.contains(other)&&other.distanceToSqr(first)<=1
                            &&LbcDimensionItems.custom(other.getItem())&&eligible(game,other));
            if(nearby.size()>1)nearby.sort(Comparator.comparingDouble(first::distanceToSqr));
            for(var second:nearby){
                if(ItemStack.isSameItemSameComponents(first.getItem(),second.getItem()))continue;
                var input=CraftingInput.of(2,1,List.of(first.getItem(),second.getItem()));
                var kind=LbcCraftingRecipe.craftingKind(input);
                // Tools with random previews, catalyst reactions, armour, bow and pipe
                // already have dedicated handlers and their own consumption rules.
                if(kind==null||kind.loot==null||switch(kind){
                    case TERRA,ELECTRO,FIRE,BLIND,AIR,STONE,TELEPORT,RUBY,ACID,CYBERKATANA,
                            ELECTRO_SHIELD,RAILGUN,SHISHGUN,METAL_DIVIDER -> true;
                    default -> false;
                })continue;
                if(publish(game,level,first,second,input,kind,visited)){
                    visited.add(second);
                    break;
                }
            }
        }
    }

    private static boolean publish(GameController game,ServerLevel level,ItemEntity first,ItemEntity second,
                                   CraftingInput input,LbcCraftingRecipe.Kind kind,Set<ItemEntity> visited){
        var result=kind.recipe.assemble(input);
        if(result.isEmpty())return false;
        var outputs=new ArrayList<ItemStack>();
        outputs.add(result);
        for(var remainder:kind.recipe.getRemainingItems(input))if(!remainder.isEmpty())outputs.add(remainder);
        if(LbcCraftingRecipe.neutralCriterion(kind)!=null&&outputs.size()<2)return false;
        var at=first.position();
        var published=new ArrayList<ItemEntity>(outputs.size());
        boolean complete=false;
        try{
            for(var stack:outputs){
                var entity=new ItemEntity(level,at.x,at.y+.1,at.z,stack);
                entity.setDefaultPickUpDelay();
                var thrower=first.getOwner()!=null?first.getOwner():second.getOwner();
                if(thrower instanceof LivingEntity owner)entity.setThrower(owner);
                game.items().markCurrentItemEpoch(entity);
                if(!level.addFreshEntity(entity))return false;
                published.add(entity);
            }
            complete=true;
        }finally{
            if(!complete)published.forEach(ItemEntity::discard);
        }
        // A newly published result cannot become a donor in this same pass.
        visited.addAll(published);
        consume(first);
        consume(second);
        LbcCraftingRecipe.present(game,kind,level,at,null);
        return true;
    }

    private static void consume(ItemEntity item){
        int count=item.getItem().getCount();
        if(count==1)item.discard();
        else item.setItem(item.getItem().copyWithCount(count-1));
    }
}
