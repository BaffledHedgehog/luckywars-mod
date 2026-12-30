package me.skywars2.game.match.events;

import java.util.*;
import me.skywars2.game.GameController;
import me.skywars2.game.gui.loadouts.LbcLoadouts;
import me.skywars2.game.gui.loadouts.VanillaKitSelections;
import me.skywars2.game.items.ItemData;
import me.skywars2.game.items.tmt.LbcTmtItems;
import me.skywars2.game.items.weapons.ranged.LbcShooters;
import me.skywars2.game.effects.magic.LbcOverload;
import me.skywars2.game.world.maps.MapManager;
import me.skywars2.game.world.maps.NativeChunkLoad;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.sounds.SoundSource;

/** Bounded festive map preparation and physical currency; existing loot/PlayerStore own rewards. */
public final class LbcNewYearEvent {
    private final GameController game;
    private final LbcNewYearSnowfall snowfall;
    public LbcNewYearSnowfall snowfall(){return snowfall;}
    private final List<BlockPos> trees=new ArrayList<>();
    private final List<BlockPos> gifts=new ArrayList<>();
    private static final String RECEIPT="new_year_gift_receipt";
    // Only the map pass issues currency. All copies of a gift, including copies
    // of an entire shulker, share one claim regardless of the resulting count.
    private final Map<String,Integer> unclaimed=new HashMap<>();
    private final Map<String,UUID> paidTo=new HashMap<>();
    public Map<String,Integer> giftCheckpoint(){return Map.copyOf(unclaimed);}
    public void restoreGiftCheckpoint(Map<String,Integer> saved){
        unclaimed.clear();unclaimed.putAll(saved);
        paidTo.keySet().removeAll(saved.keySet());
    }
    /** A player who has moved on to the hub keeps their balance. The corresponding
     * receipt must remain spent even when a chest or another copy is rewound. */
    public void restoreGiftCheckpoint(Map<String,Integer> saved,Set<UUID> restoredProfiles){
        unclaimed.clear();
        saved.forEach((receipt,value)->{
            var recipient=paidTo.get(receipt);
            if(recipient==null||restoredProfiles.contains(recipient)){
                paidTo.remove(receipt);
                unclaimed.put(receipt,value);
            }
        });
    }
    private int remaining;
    private boolean started,prepared;
    private List<net.minecraft.world.level.levelgen.structure.BoundingBox> areas=List.of();
    private int areaIndex,columnIndex,scanArea=-1,scanStart,scanStep;
    private static final TicketType TREE_TICKET=new TicketType(0,TicketType.FLAG_LOADING|TicketType.FLAG_KEEP_DIMENSION_ACTIVE);
    private final NativeChunkLoad.Leases treeLeases=new NativeChunkLoad.Leases(TREE_TICKET);
    private final NativeChunkLoad.ColdRequests coldRequests=new NativeChunkLoad.ColdRequests(4,4);
    private NativeChunkLoad.Leases.Area fallbackTickets;
    private BlockPos fallbackPoint;
    private int fallbackSpawn,fallbackRadius=16,fallbackDirection,fallbackGrid;
    private boolean scanInitialized;
    private void releaseFallback(){if(fallbackTickets!=null){fallbackTickets.close();fallbackTickets=null;}fallbackPoint=null;}
    public void beginGeneration(){
        unclaimed.clear();paidTo.clear();
        snowfall.stop();releaseFallback();remaining=0;started=false;prepared=false;scanInitialized=false;trees.clear();gifts.clear();areas=List.of();
        areaIndex=columnIndex=0;scanArea=-1;fallbackSpawn=fallbackDirection=fallbackGrid=0;fallbackRadius=16;
    }
    public boolean prepareMap(){
        if(!game.config().eventNewYear){releaseFallback();prepared=true;return true;}
        if(prepared)return true;
        if(!scanInitialized){
            scanInitialized=true;areas=new ArrayList<>(game.maps().arenaTerrainBounds());shuffle(areas,game.maps().level().getRandom());
            remaining=Math.max(8,Math.min(24,game.maps().spawns().size()*2));
        }
        var level=game.maps().level();
        for(int budget=0;budget<512&&remaining>0&&areaIndex<areas.size();budget++){
            var box=areas.get(areaIndex);int width=box.maxX()-box.minX()+1,depth=box.maxZ()-box.minZ()+1;
            if(columnIndex>=width*depth){areaIndex++;columnIndex=0;continue;}
            // Every column is visited: sparse islands cannot lose a random lottery.
            int total=width*depth;
            if(scanArea!=areaIndex){scanArea=areaIndex;scanStart=level.getRandom().nextInt(total);scanStep=1;
                if(total>1){do{scanStep=1+level.getRandom().nextInt(total-1);}while(gcd(scanStep,total)!=1);}}
            int index=(int)(((long)scanStart+(long)columnIndex++*scanStep)%total),x=box.minX()+index%width,z=box.minZ()+index/width;
            var column=new BlockPos(x,0,z);if(!level.hasChunkAt(column))continue;
            int y=level.getHeight(Heightmap.Types.WORLD_SURFACE,x,z);
            var at=new BlockPos(x,y,z);
            if(y<=level.getMinY()||y+12>=level.getMaxY()||!game.maps().arenaTerrainAt(at.below()))continue;
            var ground=level.getBlockState(at.below());
            if(!ground.isCollisionShapeFullBlock(level,at.below())||ground.is(Blocks.BARRIER)||ground.is(Blocks.BEDROCK))continue;
            if(!awayFromCages(at)||trees.stream().anyMatch(p->p.distSqr(at)<144)||!room(level,at))continue;
            plant(level,at);remaining--;return false;
        }
        if(remaining>0&&areaIndex<areas.size())return false;
        if(trees.isEmpty()&&!ensureFallbackTree())return false;
        prepared=true;remaining=0;return true;
    }
    /** Poll one leased footprint at a time; cold generation never waits on the server thread. */
    public boolean ensureFallbackTree(){return !trees.isEmpty()||fallback(game.maps().level());}
    private boolean fallback(ServerLevel level){
        for(int budget=0;budget<32;budget++){
            if(fallbackPoint==null){
                var at=nextFallback(level);
                if(!inRange(level,at)||!awayFromCages(at))continue;
                fallbackPoint=at;
                if(fallbackTickets==null)fallbackTickets=treeLeases.area(level);
            }
            var residency=fallbackTickets.resident(Vec3.atCenterOf(fallbackPoint),3,coldRequests);
            if(residency==NativeChunkLoad.Residency.WAITING)return false;
            if(residency==NativeChunkLoad.Residency.FAILED)
                throw new IllegalStateException("Could not prepare Christmas tree chunks at "+fallbackPoint);
            if(room(level,fallbackPoint,true)){plant(level,fallbackPoint);fallbackPoint=null;return true;}
            fallbackPoint=null;
        }
        return false;
    }
    private BlockPos nextFallback(ServerLevel level){
        var spawns=game.maps().spawns();
        if(fallbackSpawn<spawns.size()){
            var spawn=spawns.get(fallbackSpawn);double angle=fallbackDirection*Math.PI/4;
            var at=BlockPos.containing(spawn.position().add(fallbackRadius*Math.cos(angle),-2,fallbackRadius*Math.sin(angle)));
            if(++fallbackDirection==8){fallbackDirection=0;fallbackRadius+=8;
                if(fallbackRadius>256){fallbackRadius=16;fallbackSpawn++;}}
            return new BlockPos(at.getX(),Math.clamp(at.getY(),level.getMinY()+1,level.getMaxY()-12),at.getZ());
        }
        // If every nearby island rim is occupied, inspect the entire safe arena grid
        // above authored structures. A void sky map always has an outer air margin.
        int edge=MapManager.OUTER_ARENA_LIMIT-4,side=2*edge/8+1;
        if(fallbackGrid>=side*side)
            throw new IllegalStateException("No safe Christmas tree location outside map islands and cages");
        int index=fallbackGrid++,x=-edge+(index%side)*8,z=-edge+(index/side)*8;
        int top=areas.stream().mapToInt(BoundingBox::maxY).max().orElse(128)+2;
        int y=Math.clamp(Math.max(220,top),level.getMinY()+1,level.getMaxY()-12);
        return new BlockPos(x,y,z);
    }
    private static boolean inRange(ServerLevel level,BlockPos at){
        return at.getY()>level.getMinY()&&at.getY()+11<level.getMaxY()
                &&MapManager.insideArena(at.offset(-3,0,-3))&&MapManager.insideArena(at.offset(3,0,3));
    }
    private static int gcd(int a,int b){while(b!=0){int next=a%b;a=b;b=next;}return a;}
    public boolean awayFromCages(BlockPos at){
        return game.maps().spawns().stream().allMatch(s->{double dx=s.position().x-at.getX(),dz=s.position().z-at.getZ();return dx*dx+dz*dz>=100;});
    }
    public LbcNewYearEvent(GameController game){this.game=game;this.snowfall=new LbcNewYearSnowfall(game);}
    public int treeCount(){return trees.size();}
    public List<BlockPos> treePositions(){return List.copyOf(trees);}
    public List<BlockPos> giftPositions(){return List.copyOf(gifts);}
    public void start(){
        if(!game.config().eventNewYear)return;
        if(trees.isEmpty())beginGeneration();
        started=true;snowfall.start();
        for(var player:game.roster()){
            game.items().mana().award(player,"lbc:true_advancements/event/new_year");
            LbcOverload.notifySound(player,"lbcsounds.new_year_start",SoundSource.MASTER,1,1);
        }
    }
    public void stop(){snowfall.stop();releaseFallback();remaining=0;started=false;}
    public void tick(){
        snowfall.tick();
        if(game.config().eventNewYear&&game.server().getTickCount()%20==0){
            var root=game.server().getAdvancements().get(net.minecraft.resources.Identifier.parse("lbc:true_advancements/event/new_year"));
            if(root!=null)for(var player:game.roster())
                if(!player.getAdvancements().getOrStartProgress(root).isDone())game.items().mana().award(player,"lbc:true_advancements/event/new_year");
        }
        boolean paid=false;
        for(var player:game.roster())paid|=redeem(player);
        if(paid)game.players().save();
        if(started&&!prepared&&game.playing()&&game.server().tickRateManager().runsNormally())prepareMap();
    }
    private static boolean room(ServerLevel level,BlockPos at){return room(level,at,false);}
    private static boolean room(ServerLevel level,BlockPos at,boolean onlyAir){
        if(!inRange(level,at))return false;
        for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++){
            var cell=at.offset(dx,0,dz);if(!level.hasChunkAt(cell))return false;
            for(int dy=0;dy<11;dy++){
                var p=cell.above(dy);var state=level.getBlockState(p);
                if(!state.isAir()&&(onlyAir||!state.canBeReplaced()))return false;
            }
        }return true;
    }
    /** Caller reserves the trunk and loaded footprint. Only the seasonal map pass decorates the tree. */
    public static List<BlockPos> plantSpruce(ServerLevel level,BlockPos at,int height){
        var leaves=Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true);
        var rim=new ArrayList<BlockPos>();
        // Journaling remains enabled: all placed cells belong to ordinary map cleanup/Pride.
        for(int y=0;y<height;y++)level.setBlock(at.above(y),Blocks.SPRUCE_LOG.defaultBlockState(),2|16);
        for(int y=2;y<=height;y++){
            int radius=y==height?0:y>=height-2?1:(y%2==0?3:2);
            for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                if(x==0&&z==0&&y<height||radius>1&&Math.abs(x)==radius&&Math.abs(z)==radius)continue;
                var pos=at.offset(x,y,z);if(!level.getBlockState(pos).isAir())continue;
                level.setBlock(pos,leaves,2|16);
                if(radius>0&&(Math.abs(x)==radius||Math.abs(z)==radius))rim.add(pos);
            }
        }
        return rim;
    }
    public void plant(ServerLevel level,BlockPos at){
        if(!inRange(level,at))throw new IllegalArgumentException("Christmas tree outside arena/build limits");
        var random=level.getRandom();int height=8+random.nextInt(3);
        // Explicit ownership survives replacing the OLD recovery envelope at map completion.
        game.maps().recordGeneratedBounds(new BoundingBox(at.getX()-3,at.getY(),at.getZ()-3,
                at.getX()+3,at.getY()+height,at.getZ()+3));
        var rim=plantSpruce(level,at,height);
        shuffle(rim,random);int ornaments=Math.min(rim.size(),10+random.nextInt(11));
        for(int n=0;n<ornaments;n++)level.setBlock(rim.get(n),decoration(level).defaultBlockState(),2|16);
        var slots=new ArrayList<BlockPos>();
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)if(x!=0||z!=0){
            var p=at.offset(x,0,z);
            if(level.getBlockState(p).isAir())slots.add(p);
        }
        shuffle(slots,random);
        for(int n=0,count=Math.min(slots.size(),3+random.nextInt(4));n<count;n++){
            var pos=giftPosition(level,slots.get(n));
            // Lowered gifts can lie outside the tree's recovery box.
            if(pos.getY()<at.getY())game.maps().recordGeneratedBounds(new BoundingBox(pos));
            present(level,pos);
            gifts.add(pos);
        }
        trees.add(at.immutable());
    }
    private static BlockPos giftPosition(ServerLevel level,BlockPos slot){
        // The canopy is already in place, so the column heightmap would point
        // above the gift. Only descend through air in this loaded column.
        var chunk=level.getChunkSource().getChunkNow(slot.getX()>>4,slot.getZ()>>4);
        if(chunk==null)return slot;
        var cursor=slot.mutable();
        for(int y=slot.getY()-1;y>=level.getMinY();y--){
            if(chunk.getSection(chunk.getSectionIndex(y)).hasOnlyAir()){y&=~15;continue;}
            if(!chunk.getBlockState(cursor.setY(y)).isAir())return slot.atY(y+1);
        }
        return slot;
    }
    public static net.minecraft.world.level.block.Block decoration(ServerLevel level){
        var random=level.getRandom();var color=DyeColor.values()[random.nextInt(16)];
        return switch(random.nextInt(6)){
            case 0->Blocks.GLOWSTONE;case 1->Blocks.SHROOMLIGHT;
            case 2->switch(random.nextInt(3)){case 0->Blocks.OCHRE_FROGLIGHT;case 1->Blocks.VERDANT_FROGLIGHT;default->Blocks.PEARLESCENT_FROGLIGHT;};
            case 3->Blocks.DYED_TERRACOTTA.pick(color);case 4->Blocks.GLAZED_TERRACOTTA.pick(color);default->Blocks.CONCRETE.pick(color);
        };
    }
    public void present(ServerLevel level,BlockPos pos){
        var random=level.getRandom();boolean chest=random.nextInt(5)==0;
        level.setBlock(pos,(chest?Blocks.CHEST:Blocks.DYED_SHULKER_BOX.pick(DyeColor.values()[random.nextInt(16)])).defaultBlockState(),2|16);
        if(!(level.getBlockEntity(pos) instanceof Container box))throw new IllegalStateException("Christmas gift needs a native container");
        var slots=new ArrayList<Integer>();for(int n=0;n<box.getContainerSize();n++)slots.add(n);shuffle(slots,random);
        var at=Vec3.atCenterOf(pos);int count=1+random.nextInt(10);
        int cannons=0;
        for(int n=0;n<count;n++){
            var stack=chest?one(level,at,"lbc:uniform/custom"):giftCoin(level,at,random.nextInt(1111));
            if(LbcShooters.isSnowballCannon(stack))cannons++;
            box.setItem(slots.get(n),stack);
        }
        if(chest){
            // Only tree gifts reroll ammunition. The ordinary Lucky Block still gives three stacks.
            var themed=game.lbc().rollTable(level,at,null,"lbc:new_year/lucky_items");
            boolean bundled=themed.stream().anyMatch(LbcShooters::isSnowballCannon);
            for(var stack:themed){
                if(bundled&&stack.is(Items.SNOW_BLOCK))continue;
                if(LbcShooters.isSnowballCannon(stack))cannons++;
                box.setItem(slots.get(count++),stack.copy());
            }
        }else{
            var stack=shulkerItem(level,at,random.nextInt(ShulkerPool.SIZE));
            if(LbcShooters.isSnowballCannon(stack))cannons++;
            box.setItem(slots.get(count++),stack);
        }
        // A cannon can also come from the uniform pool. Reserve a stack for each remaining gun.
        for(int remaining=cannons;remaining>0;remaining--){
            int cap=Math.min(3,slots.size()-count-(remaining-1));
            for(int stacks=1+random.nextInt(cap);stacks>0;stacks--)
                box.setItem(slots.get(count++),new ItemStack(Items.SNOW_BLOCK,64));
        }
        box.setChanged();
    }
    // Equal weight per parent, even for kits with many items or derivative families.
    // The existing super-kit table already chooses uniformly among its parents.
    private static final class ShulkerPool {
        static final int SUPER=LbcLoadouts.grantTables(LbcLoadouts.Kind.KITS).size();
        static final int[] ORDINARY=java.util.stream.IntStream.rangeClosed(1,VanillaKitSelections.MAX)
                .filter(MatchEvents::hasKitItems).toArray();
        static final List<String> TRINKETS=LbcLoadouts.grantTables(LbcLoadouts.Kind.TRINKETS);
        static final int SIZE=SUPER+ORDINARY.length+TRINKETS.size();
    }

    private ItemStack shulkerItem(ServerLevel level,Vec3 at,int roll){
        if(roll<ShulkerPool.SUPER)return one(level,at,"lbc:new_year/super_kit_items");
        int index=roll-ShulkerPool.SUPER;
        if(index>=ShulkerPool.ORDINARY.length)
            return one(level,at,ShulkerPool.TRINKETS.get(index-ShulkerPool.ORDINARY.length));
        int kit=ShulkerPool.ORDINARY[index];
        var stacks=MatchEvents.kitStacks(level,kit);
        String table=MatchEvents.kitTable(kit);
        if(table!=null)stacks.addAll(game.lbc().rollTable(level,at,null,table));
        var reward=chooseStack(level,stacks,"kit/"+kit);
        reward.setCount(Math.min(reward.getCount(),reward.getMaxStackSize()));
        return reward;
    }

    public static String coinName(int roll){
        if(roll<0||roll>=1111)throw new IllegalArgumentException("Coin roll 0..1110");
        return roll<1000?"memcoin":roll<1100?"memcoin_silver":roll<1110?"memcoin_epic":"memcoin_gold";
    }
    private ItemStack giftCoin(ServerLevel level,Vec3 at,int roll){
        var stack=one(level,at,"lbc:new_year/"+coinName(roll));
        int value=ItemData.intValue(stack,"new_year_memcoin",0);
        if(!stack.is(Items.GOLD_NUGGET)||stack.getCount()!=1||value!=(roll<1000?1:roll<1100?10:roll<1110?100:1000))
            throw new IllegalStateException("Invalid Christmas coin template");
        String receipt=UUID.randomUUID().toString();
        CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->tag.putString(RECEIPT,receipt));
        unclaimed.put(receipt,value);
        return stack;
    }
    private ItemStack one(ServerLevel level,Vec3 at,String table){
        return chooseStack(level,game.lbc().rollTable(level,at,null,table),table);
    }
    private static ItemStack chooseStack(ServerLevel level,List<ItemStack> values,String table){
        if(values.isEmpty())throw new IllegalStateException("Empty New Year gift loot "+table);
        // Loot rolls can produce repeated copies of one native stack (e.g. Moisei's
        // sixteen stacks of dirt). Keep their grant count while making one stack the choice.
        var coalesced=new ArrayList<ItemStack>();
        for(var value:values){
            int match=-1;
            for(int i=0;i<coalesced.size();i++)if(ItemStack.isSameItemSameComponents(coalesced.get(i),value)){match=i;break;}
            if(match<0)coalesced.add(value.copy());
            else coalesced.get(match).grow(value.getCount());
        }
        return coalesced.get(level.getRandom().nextInt(coalesced.size())).copy();
    }
    private static <T>void shuffle(List<T> values,net.minecraft.util.RandomSource random){
        for(int n=values.size()-1;n>0;n--){int other=random.nextInt(n+1);Collections.swap(values,n,other);}
    }
    public boolean redeem(ServerPlayer player){
        if(unclaimed.isEmpty()||!game.config().eventNewYear)return false;
        long amount=0;
        var recipient=player.getUUID();
        for(int slot=0;slot<player.getInventory().getContainerSize();slot++)amount+=consume(player.getInventory().getItem(slot),recipient);
        for(var slot:EquipmentSlot.values())amount+=consume(player.getItemBySlot(slot),recipient);
        amount+=consume(player.containerMenu.getCarried(),recipient);
        if(amount==0)return false;
        var profile=game.players().get(player.getUUID());profile.memcoins=(int)Math.min(Integer.MAX_VALUE,(long)profile.memcoins+amount);
        LbcSeasonalEvents.notifyMemcoins(player,amount);
        player.getInventory().setChanged();player.inventoryMenu.broadcastChanges();
        if(player.containerMenu!=player.inventoryMenu)player.containerMenu.broadcastChanges();
        return true;
    }
    private int consume(ItemStack stack,UUID recipient){
        if(!stack.is(Items.GOLD_NUGGET)||LbcTmtItems.matches(stack))return 0;
        String receipt=ItemData.stringValue(stack,RECEIPT,"");
        if(receipt.isEmpty())return 0;
        int value=ItemData.intValue(stack,"new_year_memcoin",0);
        if(!unclaimed.remove(receipt,value))return 0;
        if(me.skywars2.game.match.rooms.RoomHost.enabled())paidTo.put(receipt,recipient);
        stack.setCount(0);return value;
    }
}
