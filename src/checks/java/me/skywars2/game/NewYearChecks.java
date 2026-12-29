package me.skywars2.game;

import java.util.*;
import me.skywars2.SkyWars2;
import me.skywars2.game.items.ItemData;
import me.skywars2.game.items.weapons.melee.LbcFatherFrostStaff;
import me.skywars2.game.items.weapons.ranged.LbcShooters;
import me.skywars2.game.match.events.LbcNewYearEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Native festive geometry, actual loot and exactly-once physical currency redemption. */
public final class NewYearChecks {
    private NewYearChecks(){}
    static void require(boolean value,String why){if(!value)throw new IllegalStateException("New Year: "+why);}
    private static void winRewards(GameController game,WoolBucketChecks.Fixture f){
        var service=game.items().seasonal();
        var first=f.owner.getUUID();var second=f.other.getUUID();
        var a=game.players().get(first);var b=game.players().get(second);
        var resolver=game.server().getPlayerList().getPlayersByUUID();
        var random=game.maps().level().getRandom();
        var original=me.skywars2.game.match.checkpoints.MatchRandomState.capture(random);
        var settings=game.config();
        boolean halloween=settings.eventHalloween,newYear=settings.eventNewYear,tournament=settings.eventTournament;
        int wallet=a.memcoins,otherWallet=b.memcoins;
        try {
            settings.eventNewYear=true;settings.eventHalloween=false;settings.eventTournament=false;
            service.finished(List.of());
            require(a.memcoins==wallet&&b.memcoins==otherWallet,"no award for draw");
            require(resolver.remove(second,f.other),"offline teammate fixture");
            var covered=new BitSet(100);
            int[] totals=new int[3];
            for(int seed=0;seed<100000&&covered.cardinality()<100;seed++){
                random.setSeed(seed);int roll=random.nextInt(100);
                if(covered.get(roll))continue;
                covered.set(roll);random.setSeed(seed);
                int before=a.memcoins,offline=b.memcoins;f.client.packets().clear();
                service.finished(List.of(first,second));
                int delta=a.memcoins-before;
                require(delta==b.memcoins-offline,"same award to offline teammate");
                var messages=f.client.packets().stream().filter(net.minecraft.network.protocol.game.ClientboundSystemChatPacket.class::isInstance)
                        .map(net.minecraft.network.protocol.game.ClientboundSystemChatPacket.class::cast).toList();
                require(messages.size()==1&&!messages.getFirst().overlay(),"one private win message");
                var message=messages.getFirst().content();
                if(delta==4300){
                    totals[2]++;
                    var letters=message.getSiblings();
                    require(letters.size()==41&&letters.getFirst().getStyle().getColor().getValue()==0xff0000
                            &&letters.getLast().getStyle().getColor().getValue()==0xff55ff,"jackpot gradient endpoints");
                    for(int i=1;i<letters.size();i++)require(letters.get(i).getStyle().getColor().getValue()>
                            letters.get(i-1).getStyle().getColor().getValue(),"smooth RGB progression");
                }else{
                    require(delta==30||delta==350,"known seasonal amount");
                    totals[delta==30?0:1]++;
                    require(message.getStyle().getColor().getValue()==(delta==30?0xffff55:0xffaa00)
                            &&message.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tr
                            &&tr.getKey().equals(delta==30?"skywars2.new_year.win.30":"skywars2.new_year.win.350"),"tier text and color");
                }
            }
            require(Arrays.equals(totals,new int[]{90,9,1}),"every percentile paid exactly once");
            int before=a.memcoins;
            settings.eventNewYear=false;service.finished(List.of(first));
            require(a.memcoins==before,"no New Year reward off season");
            settings.eventHalloween=true;service.finished(List.of(first));
            require(Set.of(100,250,1500).contains(a.memcoins-before),"Halloween still pays its own tier");
            settings.eventNewYear=true;before=a.memcoins;service.finished(List.of(first));
            require(Set.of(30,350,4300).contains(a.memcoins-before),"one holiday award if both flags are set");
        } finally {
            resolver.putIfAbsent(second,f.other);
            original.restore(random);a.memcoins=wallet;b.memcoins=otherWallet;
            settings.eventNewYear=newYear;settings.eventHalloween=halloween;settings.eventTournament=tournament;
        }
    }
    private static void creativeSnowSlot(WoolBucketChecks.Fixture f){
        var owner=f.owner;
        var mode=owner.gameMode.getGameModeForPlayer();
        var inventory=owner.getInventory();
        var saved=inventory.getItem(5);
        var wand=f.loot("lbc:new_year/snowferz");
        var cannon=f.loot("lbc:new_year/snowball_cannon");
        try{
            owner.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            inventory.setItem(5,wand);
            owner.inventoryMenu.broadcastChanges();
            f.client.packets().clear();
            owner.connection.handleSetCreativeModeSlot(new net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket(41,cannon.copyWithCount(24)));
            require(cannon.getMaxStackSize()==1&&inventory.getItem(5)==wand,"oversized creative prediction cannot replace the wand");
            require(f.client.packets().stream().anyMatch(packet->packet instanceof net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket p
                    &&p.slot()==5&&ItemStack.matches(p.contents(),wand)),"correct the client hotbar image even if the server stack did not change");
            owner.connection.handleSetCreativeModeSlot(new net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket(41,cannon.copy()));
            require(ItemStack.matches(inventory.getItem(5),cannon),"a single legal creative cannon is accepted");
        }finally{
            inventory.setItem(5,saved);
            owner.setGameMode(mode);
            owner.inventoryMenu.broadcastChanges();
            f.client.packets().clear();
        }
    }

    private static void festiveLuckyGate(){
        // Check the actual shipped branch without counting year-round drops of the same items.
        try(var stream=NewYearChecks.class.getResourceAsStream("/data/lbc/loot_table/lucky_items.json")){
            require(stream!=null,"packaged lucky item pool");
            var table=com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var branches=table.getAsJsonArray("pools").get(0).getAsJsonObject().getAsJsonArray("entries")
                    .get(0).getAsJsonObject().getAsJsonArray("children");
            int gates=0;
            for(var entry:branches){
                var branch=entry.getAsJsonObject();
                if(!branch.has("value")||!branch.get("value").getAsString().equals("lbc:new_year/lucky_items"))continue;
                var terms=branch.getAsJsonObject("condition").getAsJsonArray("terms");
                var score=terms.get(0).getAsJsonObject().getAsJsonObject("value");
                require(score.get("score").getAsString().equals("lbc.event")&&score.getAsJsonObject("target").get("name").getAsString().equals("new_year")
                        &&terms.get(1).getAsJsonObject().get("chance").getAsDouble()==0.1,"New Year bonus roll is ten percent");
                gates++;
            }
            require(gates==1,"one New Year bonus gate");
        }catch(java.io.IOException e){throw new IllegalStateException(e);}
    }
    public static void run(GameController game){
        festiveLuckyGate();
        require(game.items().newYear().treeCount()>0,"actual map preparation generated festive trees");
        require(game.items().newYear().treePositions().stream().allMatch(game.items().newYear()::awayFromCages),"all generated trees stay10blocks fromcagecenters");
        int[] counts=new int[4];for(int n=0;n<1111;n++){
            var name=LbcNewYearEvent.coinName(n);counts[name.equals("memcoin")?0:name.endsWith("silver")?1:name.endsWith("epic")?2:3]++;
        }
        require(Arrays.equals(counts,new int[]{1000,100,10,1}),"exact denomination weights");
        try(var f=new WoolBucketChecks.Fixture(game,false)){
            f.prepareParticipants();var at=f.owner.blockPosition().above(8);var service=game.items().newYear();
            winRewards(game,f);
            creativeSnowSlot(f);
            for(var item:Map.of("father_frost_staff","c","santa_contract","s","snowball_cannon","c","snowferz","b").entrySet()){
                var stack=f.loot("lbc:new_year/"+item.getKey());
                var tier=Identifier.parse("lbc:tier_"+item.getValue());
                require(tier.equals(stack.get(DataComponents.TOOLTIP_STYLE))
                        &&tier.equals(stack.getItem().getDefaultInstance().get(DataComponents.TOOLTIP_STYLE)),
                        item.getKey()+" loot and default tier "+tier);
            }
            for(var p:BlockPos.betweenClosed(at.offset(-4,-1,-4),at.offset(4,12,4))){f.level.getChunkAt(p);f.remember(p);f.level.setBlock(p,p.getY()==at.getY()-1?Blocks.STONE.defaultBlockState():Blocks.AIR.defaultBlockState(),2|16);}
            service.plant(f.level,at);int ornaments=0,boxes=0;
            for(var p:BlockPos.betweenClosed(at.offset(-3,0,-3),at.offset(3,11,3))){
                var state=f.level.getBlockState(p);
                if(f.level.getBlockEntity(p) instanceof Container box){
                    boxes++;checkGift(box,state.is(Blocks.CHEST));
                }else if(!state.isAir()&&!state.is(Blocks.SPRUCE_LOG)&&!state.is(Blocks.SPRUCE_LEAVES))ornaments++;
            }
            require(ornaments>=10&&ornaments<=20&&boxes>=3&&boxes<=6,"10..20edge ornaments and3..6gifts");
            giftHeights(game,f,at);
            var sample=at.offset(4,0,4);var random=me.skywars2.game.match.checkpoints.MatchRandomState.capture(f.level.getRandom());
            try{
                f.level.getRandom().setSeed(20261228L);
                boolean seen=false;
                for(int i=0;i<256&&!seen;i++){
                    service.present(f.level,sample);
                    var box=(Container)f.level.getBlockEntity(sample);
                    seen=checkGift(box,f.level.getBlockState(sample).is(Blocks.CHEST));
                    box.clearContent();f.level.setBlock(sample,Blocks.AIR.defaultBlockState(),2|16);
                }
                require(seen,"seeded native tree gifts include a cannon");
            }finally{random.restore(f.level.getRandom());}
            giftFamilies(game,f,service);
            for(var key:List.of("santa_contract","snowball_cannon")){
                var description=game.server().getAdvancements().get(net.minecraft.resources.Identifier.parse("lbc:true_advancements/event/new_year/"+key)).value().display().orElseThrow().description();
                require(net.minecraft.network.chat.TextColor.fromLegacyFormat(net.minecraft.ChatFormatting.GREEN).equals(description.getStyle().getColor()),"lime advancement description "+key);
            }
            int before=game.players().get(f.owner.getUUID()).memcoins;
            var originalGifts=service.giftCheckpoint();
            try{
                int slot=0;
                for(var path:List.of("new_year","items"))for(var name:List.of("memcoin","memcoin_silver","memcoin_epic","memcoin_gold")){
                    var stack=f.loot("lbc:"+path+"/"+name);
                    require(!stack.isEmpty()&&!ItemData.contains(stack,"new_year_gift_receipt"),"unissued template "+path+"/"+name);
                    f.owner.getInventory().setItem(slot++,stack.copyWithCount(64));
                }
                require(!service.redeem(f.owner)&&game.players().get(f.owner.getUUID()).memcoins==before,
                        "no direct or public alias loot template can pay");
                var gift=LbcNewYearEvent.class.getDeclaredMethod("giftCoin",net.minecraft.server.level.ServerLevel.class,net.minecraft.world.phys.Vec3.class,int.class);
                gift.setAccessible(true);
                for(int roll:new int[]{0,1000,1100,1110}){
                    var stack=(ItemStack)gift.invoke(service,f.level,f.home,roll);
                    f.owner.getInventory().setItem(slot++,stack.copyWithCount(64));
                    f.owner.getInventory().setItem(slot++,stack.copy());
                }
                var issued=service.giftCheckpoint();
                var replay=f.owner.getInventory().getItem(slot-1).copy();
                f.client.packets().clear();f.audience.packets().clear();
                require(service.redeem(f.owner)&&game.players().get(f.owner.getUUID()).memcoins==before+1111,"all denominations redeem exacttotal");
                var messages=f.client.packets().stream().filter(net.minecraft.network.protocol.game.ClientboundSystemChatPacket.class::isInstance).map(net.minecraft.network.protocol.game.ClientboundSystemChatPacket.class::cast).toList();
                require(messages.size()==1&&!messages.getFirst().overlay(),"one aggregated pickup chat message");
                var expected=net.minecraft.network.chat.Component.translatable("you_got").withStyle(net.minecraft.ChatFormatting.YELLOW)
                        .append(net.minecraft.network.chat.Component.literal("1111").withStyle(net.minecraft.ChatFormatting.GOLD))
                        .append(net.minecraft.network.chat.Component.translatable("memcoins").withStyle(net.minecraft.ChatFormatting.GOLD));
                require(messages.getFirst().content().equals(expected),"same colored component tree as Halloween");
                require(f.audience.packets().stream().noneMatch(net.minecraft.network.protocol.game.ClientboundSystemChatPacket.class::isInstance),"pickup chat is private");
                require(!service.redeem(f.owner),"no duplicated redemption");
                require(f.client.packets().stream().filter(net.minecraft.network.protocol.game.ClientboundSystemChatPacket.class::isInstance).count()==1,"repeat redemption sends no duplicate feedback");
                var otherWallet=game.players().get(f.other.getUUID());
                int otherBefore=otherWallet.memcoins;
                var otherItem=f.other.getInventory().getItem(0);
                try {
                    f.other.getInventory().setItem(0,replay.copyWithCount(64));
                    require(!service.redeem(f.other)&&otherWallet.memcoins==otherBefore,
                            "transferring a copied gold stack cannot pay a different wallet");
                    require(f.audience.packets().stream().noneMatch(net.minecraft.network.protocol.game.ClientboundSystemChatPacket.class::isInstance),
                            "the second holder gets no spurious success message");
                    try(var replacement=new RegenerationBeltChecks.ScheduledClient(game,f.owner)){
                        replacement.packets().clear();
                        f.owner.getInventory().setItem(slot,replay.copy());
                        require(!service.redeem(f.owner)&&game.players().get(f.owner.getUUID()).memcoins==before+1111,
                                "replacement player connection does not renew a spent claim");
                        require(replacement.packets().stream().noneMatch(net.minecraft.network.protocol.game.ClientboundSystemChatPacket.class::isInstance),
                                "replaying a spent claim on a fresh connection is silent");
                    }
                    var independent=(ItemStack)gift.invoke(service,f.level,f.home,1110);
                    var oldId=UUID.fromString(ItemData.stringValue(replay,"new_year_gift_receipt",""));
                    var newId=UUID.fromString(ItemData.stringValue(independent,"new_year_gift_receipt",""));
                    require(!oldId.equals(newId),"two issued coins of the same denomination have independent IDs");
                    f.other.getInventory().setItem(0,independent);
                    require(service.redeem(f.other)&&otherWallet.memcoins==otherBefore+1000,
                            "a genuinely new gold coin still pays the second player");
                }finally{
                    f.other.getInventory().setItem(0,otherItem);
                    otherWallet.memcoins=otherBefore;
                }
                require(service.giftCheckpoint().equals(originalGifts),"minted claims retired exactly once");
                service.restoreGiftCheckpoint(issued);game.players().get(f.owner.getUUID()).memcoins=before;
                f.owner.getInventory().setItem(slot,replay);
                require(service.redeem(f.owner)&&game.players().get(f.owner.getUUID()).memcoins==before+1111,
                        "rewound currency and wallets replay consistently");
            }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
            finally{service.restoreGiftCheckpoint(originalGifts);game.players().get(f.owner.getUUID()).memcoins=before;}
        }
        SkyWars2.LOGGER.info("[check] PASS new-year (native tree/gifts/loot, uneven ground, void, exact currency weights and once-only redemption)");
    }
    private static void giftHeights(GameController game,WoolBucketChecks.Fixture f,BlockPos origin){
        // Every possible slot has the same test condition regardless of the random draw.
        for(boolean voidBelow:new boolean[]{false,true}){
            var at=origin.atY(f.level.getMinY()+(voidBelow?6:38));
            for(var p:BlockPos.betweenClosed(at.offset(-3,voidBelow?-6:-21,-3),at.offset(3,11,3))){
                int depth=2+Math.floorMod(p.getX()+3*p.getZ(),19);
                boolean floor=!voidBelow&&(p.getY()==at.getY()-depth-1||p.getY()==at.getY()-21);
                f.set(p,floor?Blocks.STONE.defaultBlockState():Blocks.AIR.defaultBlockState());
            }
            var event=new LbcNewYearEvent(game);
            event.plant(f.level,at);
            var gifts=event.giftPositions();
            require(gifts.size()>=3&&gifts.size()<=6,"gift count preserved on uneven or missing ground");
            for(var p:gifts){
                int depth=voidBelow?0:2+Math.floorMod(p.getX()+3*p.getZ(),19);
                require(p.getY()==at.getY()-depth,"first surface below the canopy, original height over void");
                require(voidBelow?f.level.getBlockState(p.below()).isAir():f.level.getBlockState(p.below()).is(Blocks.STONE),
                        "gift does not replace its support or add a platform");
                require(f.level.getBlockEntity(p) instanceof Container,"native container at final position");
                checkGift((Container)f.level.getBlockEntity(p),f.level.getBlockState(p).is(Blocks.CHEST));
            }
        }
    }
    private static boolean checkGift(Container box,boolean chest){
        int currency=0,other=0,cannons=0,snow=0;boolean themed=false;
        for(int i=0;i<box.getContainerSize();i++){
            var stack=box.getItem(i);if(stack.isEmpty())continue;
            if(ItemData.intValue(stack,"new_year_memcoin",0)>0){currency++;require(!chest&&stack.getCount()==1
                    &&ItemData.contains(stack,"new_year_gift_receipt"),"one issued coin per dedicated shulker slot only");}
            else other++;
            if(LbcShooters.isSnowballCannon(stack))cannons++;
            if(stack.is(Items.SNOW_BLOCK)&&stack.getCount()==64)snow++;
            themed|=ItemData.intValue(stack,"santa_contract",0)==1||LbcFatherFrostStaff.matches(stack)||ItemData.intValue(stack,"snowferz",0)==1;
        }
        if(cannons>0)require(snow>=cannons&&snow<=3*cannons,"each snowball cannon has 1..3 full snow stacks");
        if(!chest)require(currency>=1&&currency<=10&&other==(cannons>0?1+snow:1),"shulker contains 1..10 coins and one kit item or trinket");
        else{
            require(other>=2&&other<=11+3*cannons,"chest contains 1..10 items and the complete themed reward");
            require(themed||cannons>0,"chest guarantees a New Year item rather than ammunition alone");
        }
        return cannons>0;
    }
    private static void giftFamilies(GameController game,WoolBucketChecks.Fixture f,LbcNewYearEvent service){
        try{
            var shulker=LbcNewYearEvent.class.getDeclaredMethod("shulkerItem",net.minecraft.server.level.ServerLevel.class,net.minecraft.world.phys.Vec3.class,int.class);
            shulker.setAccessible(true);
            var trinkets=me.skywars2.game.gui.loadouts.LbcLoadouts.grantTables(
                    me.skywars2.game.gui.loadouts.LbcLoadouts.Kind.TRINKETS);
            require(trinkets.size()==23,"all physical trinkets");
            for(int index=0;index<50+trinkets.size();index++){
                var gift=(ItemStack)shulker.invoke(service,f.level,f.home,index);
                require(!gift.isEmpty(),"physical shulker reward "+index);
                if(index==30)require(gift.is(Items.CHAINMAIL_CHESTPLATE)&&gift.isEnchanted(),"ordinary kit enchantments");
                if(index>=25&&index<50)require(gift.getCount()<=gift.getMaxStackSize(),"one legal ordinary kit stack");
                if(index==48)require(gift.is(Items.SNOWBALL)||gift.is(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(
                        Identifier.parse("skywars2:christmas_snowman_egg"))),"snowman kit table");
                if(index==49)require(gift.is(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(
                        Identifier.parse("skywars2:christmas_donkey_egg"))),"donkey kit table");
                if(index>=50)require(game.lbc().rollTable(f.level,f.home,null,trinkets.get(index-50)).stream()
                        .anyMatch(stack->stack.is(gift.getItem())),"canonical trinket "+index);
            }
            var one=LbcNewYearEvent.class.getDeclaredMethod("one",net.minecraft.server.level.ServerLevel.class,net.minecraft.world.phys.Vec3.class,String.class);one.setAccessible(true);
            boolean sand=false,dirt=false,compost=false,pill=false,rocket=false,banana=false;
            for(int i=0;i<96;i++){
                var stack=(ItemStack)one.invoke(service,f.level,f.home,"lbc:new_year/super_kits/gaara");
                if(stack.is(net.minecraft.world.item.Items.SAND)||stack.is(net.minecraft.world.item.Items.RED_SAND)){sand=true;require(stack.getCount()==64,"original full sand stack");}
                stack=(ItemStack)one.invoke(service,f.level,f.home,"lbc:new_year/super_kits/moisei");
                dirt|=stack.is(net.minecraft.world.item.Items.DIRT);require(stack.getCount()==16*64,"sixteen full dirt-stack grants coalesce without losing count");
                stack=(ItemStack)one.invoke(service,f.level,f.home,"lbc:new_year/super_kits/phd");
                if(stack.is(net.minecraft.world.item.Items.BONE_MEAL)){compost=true;require(stack.getCount()==3,"three compost rolls coalesce");}
                pill|=me.skywars2.game.items.food.LbcPills.pillId(stack)>=0;
                stack=(ItemStack)one.invoke(service,f.level,f.home,"lbc:new_year/super_kits/steampunk");
                if(stack.is(me.skywars2.game.items.tools.LbcSteampunkRocket.TOKEN)){rocket=true;require(stack.getCount()==3,"three native rockets");}
                stack=(ItemStack)one.invoke(service,f.level,f.home,"lbc:new_year/super_kits/palm_with_bananas");
                if(ItemData.intValue(stack,"eat_banana",0)==1){banana=true;require(stack.getCount()>=3&&stack.getCount()<=6,"original banana group amount");}
            }
            require(sand&&dirt&&compost&&pill&&rocket&&banana,"actual base grants and parent-scoped physical derivatives produced");
        }catch(ReflectiveOperationException e){throw new IllegalStateException("Native gift selection",e);}
    }
}
