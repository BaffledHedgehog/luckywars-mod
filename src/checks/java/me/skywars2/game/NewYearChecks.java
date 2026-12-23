package me.skywars2.game;

import java.util.*;
import me.skywars2.SkyWars2;
import me.skywars2.game.items.ItemData;
import me.skywars2.game.match.events.LbcNewYearEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** Native festive geometry, actual loot and exactly-once physical currency redemption. */
public final class NewYearChecks {
    private NewYearChecks(){}
    static void require(boolean value,String why){if(!value)throw new IllegalStateException("New Year: "+why);}
    public static void run(GameController game){
        require(game.items().newYear().treeCount()>0,"actual map preparation generated festive trees");
        require(game.items().newYear().treePositions().stream().allMatch(game.items().newYear()::awayFromCages),"all generated trees stay10blocks fromcagecenters");
        int[] counts=new int[4];for(int n=0;n<1111;n++){
            var name=LbcNewYearEvent.coinName(n);counts[name.equals("memcoin")?0:name.endsWith("silver")?1:name.endsWith("epic")?2:3]++;
        }
        require(Arrays.equals(counts,new int[]{1000,100,10,1}),"exact denomination weights");
        try(var f=new WoolBucketChecks.Fixture(game,false)){
            f.prepareParticipants();var at=f.owner.blockPosition().above(8);var service=game.items().newYear();
            for(var p:BlockPos.betweenClosed(at.offset(-4,-1,-4),at.offset(4,12,4))){f.level.getChunkAt(p);f.remember(p);f.level.setBlock(p,p.getY()==at.getY()-1?Blocks.STONE.defaultBlockState():Blocks.AIR.defaultBlockState(),2|16);}
            service.plant(f.level,at);int ornaments=0,boxes=0;
            for(var p:BlockPos.betweenClosed(at.offset(-3,0,-3),at.offset(3,11,3))){
                var state=f.level.getBlockState(p);
                if(f.level.getBlockEntity(p) instanceof Container box){
                    boxes++;int currency=0,other=0;
                    for(int i=0;i<box.getContainerSize();i++){
                        var stack=box.getItem(i);if(stack.isEmpty())continue;
                        if(ItemData.intValue(stack,"new_year_memcoin",0)>0){currency++;require(stack.getCount()==1,"separate currency slots");}else other++;
                    }
                    if(!state.is(Blocks.CHEST))require(currency>=1&&currency<=10&&other==1,"native shulker contains1..10coins+one superkit item");
                    else {require(other>=2&&other<=14,"native chest contains1..10items+complete themed reward");
                        boolean themed=false;for(int slot=0;slot<box.getContainerSize();slot++){var stack=box.getItem(slot);themed|=ItemData.intValue(stack,"santa_contract",0)==1||ItemData.intValue(stack,"snowball_cannon",0)==1;}
                        require(themed,"native chest guarantees a New Year item rather than random ammunition");}
                }else if(!state.isAir()&&!state.is(Blocks.SPRUCE_LOG)&&!state.is(Blocks.SPRUCE_LEAVES))ornaments++;
            }
            require(ornaments>=10&&ornaments<=20&&boxes>=3&&boxes<=6,"10..20edge ornaments and3..6gifts");
            int before=game.players().get(f.owner.getUUID()).memcoins;
            try{
                int slot=0;
                for(var name:List.of("memcoin","memcoin_silver","memcoin_epic","memcoin_gold")){
                    var stack=game.lbc().rollTable(f.level,f.home,f.owner,"lbc:new_year/"+name).getFirst().copyWithCount(1);
                    f.owner.getInventory().setItem(slot++,stack);
                }
                require(service.redeem(f.owner)&&game.players().get(f.owner.getUUID()).memcoins==before+1111,"all denominations redeem exacttotal");
                require(!service.redeem(f.owner),"no duplicated redemption");
            }finally{game.players().get(f.owner.getUUID()).memcoins=before;}
        }
        SkyWars2.LOGGER.info("[check] PASS new-year (native tree/gifts/loot, exact currency weights and once-only redemption)");
    }
}
