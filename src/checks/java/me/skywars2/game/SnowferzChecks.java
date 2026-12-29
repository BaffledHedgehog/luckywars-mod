package me.skywars2.game;

import me.skywars2.SkyWars2;
import me.skywars2.game.academy.LbcAcademy;
import me.skywars2.game.items.gadgets.LbcModeScroll;
import me.skywars2.game.items.wands.LbcFartus;
import me.skywars2.game.items.wands.LbcWands;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.ScoreHolder;

public final class SnowferzChecks {
    private static void require(boolean value,String why){
        if(!value)throw new IllegalStateException("Snowferz: "+why);
    }
    public static void run(GameController game){
        var items=game.items();var wand=items.snowferz();var hand=InteractionHand.MAIN_HAND;
        require(wand.displays()==0&&wand.activeStorms()==0,"isolated scene");
        var goal=game.server().getAdvancements().get(Identifier.parse("lbc:true_advancements/event/new_year/ice_queen"));
        require(goal!=null,"Ice Queen loaded");
        var display=goal.value().display().orElseThrow();
        var icon=display.icon().create();
        require(display.type()==AdvancementType.GOAL&&Identifier.parse("lbc:snowferz").equals(icon.get(DataComponents.ITEM_MODEL))
                &&icon.getOrDefault(DataComponents.ENCHANTMENT_GLINT_OVERRIDE,false),"glinting Snowferz goal");
        try(var f=new WoolBucketChecks.Fixture(game,false)){
            f.prepareParticipants();
            var owner=f.owner;var other=f.other;
            // Cross the column boundary on tick six, not after five additions
            // of 0.1 whose rounding depends on the fixture's world coordinates.
            var at=Vec3.atCenterOf(BlockPos.containing(f.home)).add(0,14.5,-.05);
            f.move(owner,at);owner.setShiftKeyDown(false);owner.setYRot(0);owner.setXRot(0);
            try{
                var raw=f.loot("lbc:new_year/snowferz");
                require(raw.is(LbcWands.SNOWFERZ)&&LbcWands.commonWand(raw)&&items.academy().canStudy(raw)
                        &&LbcFartus.data(raw).getIntOr("transformable",0)==1,"loot, reforge, Academy admission");
                owner.setItemInHand(hand,raw);
                var mana=items.mana();
                int cost=mana.score(ScoreHolder.forNameOnly("snowferz_mana_use"),"lbc.math").get();
                require(cost==3000,"configured cost");mana.set(owner,cost-1);
                require(!items.wands().use(owner,hand)&&wand.displays()==0,"underfunded");
                mana.set(owner,cost*10);
                var ground=BlockPos.containing(at.add(0,-1,4));
                for(int x=-1;x<=1;x++)for(int z=-1;z<=2;z++)f.set(ground.offset(x,0,z),Blocks.AIR.defaultBlockState());
                f.set(ground,Blocks.SNOW_BLOCK.defaultBlockState());
                f.set(ground.above(),Blocks.SNOW.defaultBlockState());
                require(items.wands().use(owner,hand)&&mana.get(owner)==cost*9&&wand.displays()==1,"debit and first ring");
                var rings=f.level.getEntitiesOfClass(Display.ItemDisplay.class,owner.getBoundingBox().inflate(14),
                        ring->ring.entityTags().contains("skywars2.snowferz"));
                require(rings.size()==1,"ring display count");
                for(var ring:rings){
                    var tag=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,f.level.registryAccess());
                    ring.saveWithoutId(tag);
                    var light=tag.buildResult().getCompoundOrEmpty("brightness");
                    require(light.getIntOr("block",-1)==15&&light.getIntOr("sky",-1)==15,"ring brightness override");
                }
                var axis=at.add(0,4,4);
                var arrow=new net.minecraft.world.entity.projectile.arrow.Arrow(EntityTypes.ARROW,f.level);
                arrow.setOwner(other);arrow.setPos(axis.add(3.75,0,0));arrow.setDeltaMovement(3,0,0);
                require(f.level.addFreshEntity(arrow),"fast outbound arrow");f.own(arrow);
                var iceWand=items.iceWand();
                require(iceWand.count()==0,"isolated ice projectiles");
                try{
                    require(iceWand.scriptShot(owner,hand,raw,axis.add(-3.75,0,0),new Vec3(-1,0,0)),"magical shot");
                    var iceShot=iceWand.shotSnapshot().getFirst();
                    for(int i=0;i<4;i++){
                        wand.tick();
                        for(var shot:java.util.List.<net.minecraft.world.entity.projectile.Projectile>of(arrow,iceShot)){
                            var before=shot.position().subtract(axis);
                            var next=shot.position().add(shot.getDeltaMovement());
                            var after=next.subtract(axis.add(0,0,.1));
                            require(before.x*after.z-before.z*after.x>.5&&after.horizontalDistance()<2
                                    &&after.y>before.y,"strong capture, spin and lift "+i);
                            shot.setPos(next);
                        }
                        axis=axis.add(0,0,.1);
                    }
                    require(arrow.getOwner()==other&&iceShot.getOwner()==owner,"projectile ownership retained");
                }finally{f.discard(arrow);iceWand.forget(owner);}
                require(f.level.getBlockState(ground).is(Blocks.SNOW_BLOCK)
                        &&f.level.getBlockState(ground.above()).is(Blocks.SNOW),"lift cadence");
                wand.tick();
                require(f.level.getBlockState(ground).isAir()&&wand.displays()==4,"one physical lift, got "+f.level.getBlockState(ground)+" and "+wand.displays()+" displays");
                require(f.level.getBlockState(ground.above()).isAir(),"unsupported snow removed by lift neighbour update");
                // Ticks 6..9 stay in one column, before the next physical lift.
                var column=ground.south();
                f.set(column.above(8),Blocks.STONE.defaultBlockState());
                for(int y=column.getY();y>=f.level.getMinY();y--){
                    var cell=column.atY(y);
                    if(!f.level.getBlockState(cell).isAir())f.set(cell,Blocks.AIR.defaultBlockState());
                }
                var ring=rings.getFirst();
                double initialY=ring.getY();
                wand.tick();
                require(ring.getY()==initialY,"no descent into the void or attraction to a roof");
                f.set(column.below(4),Blocks.STONE.defaultBlockState());
                wand.tick();wand.tick();
                require(Math.abs(ring.getY()-initialY+.2)<1e-6,"descends toward terrain below a roof");
                f.set(column,Blocks.SNOW_BLOCK.defaultBlockState());
                double near=ring.getY();
                wand.tick();
                require(ring.getY()==near,"no sinking into nearby ground");
                // The descent put the lowest ring 0.2 blocks INSIDE the center
                // support. A random scan starting near ring zero could correctly
                // pick that snow instead of our side witness. Isolate the volume
                // and place the competing floor block one cell off the axis.
                for(var pos:BlockPos.betweenClosed(column.offset(-3,0,-3),column.offset(3,10,3)))
                    if(!f.level.getBlockState(pos).isAir())f.set(pos.immutable(),Blocks.AIR.defaultBlockState());
                f.set(column,Blocks.BEDROCK.defaultBlockState());
                f.set(column.west(),Blocks.SNOW_BLOCK.defaultBlockState());
                var side=column.above(8).east();
                var outside=column.above(2).east(2);
                f.set(column.above(8),Blocks.BEDROCK.defaultBlockState());
                f.set(side,Blocks.STONE.defaultBlockState());
                f.set(outside,Blocks.STONE.defaultBlockState());
                wand.tick();
                require(f.level.getBlockState(side).isAir()&&wand.displays()==8,"upper ring lifts one side block on tick ten: "
                        +f.level.getBlockState(side)+", displays="+wand.displays());
                require(f.level.getBlockState(column.west()).is(Blocks.SNOW_BLOCK)
                        &&f.level.getBlockState(column).is(Blocks.BEDROCK)
                        &&f.level.getBlockState(column.above(8)).is(Blocks.BEDROCK)
                        &&f.level.getBlockState(outside).is(Blocks.STONE),"shared budget, protected core and narrow base");
                f.set(column.above(8),Blocks.AIR.defaultBlockState());
                wand.forget(owner);
                require(wand.displays()==2&&wand.debrisCount()==2,"ground and funnel debris survive cancellation");
                wand.stop();
                require(items.wands().use(owner,hand)&&items.wands().use(owner,hand)&&wand.activeStorms()==2,"overlapping storms");
                wand.tick();
                var overlap=f.level.getEntitiesOfClass(Display.ItemDisplay.class,owner.getBoundingBox().inflate(14),
                        r->!r.isRemoved()&&r.entityTags().contains("skywars2.snowferz"));
                require(overlap.size()==2&&overlap.stream().allMatch(r->r.getDeltaMovement().lengthSqr()==0),
                        "neither storm accelerates the other's displays");
                wand.stop();
                require(overlap.stream().allMatch(Display::isRemoved)&&wand.displays()==0,"no trailing rings on reset");

                // A failed attempt must neither promote the item nor leave falling helpers.
                var data=LbcFartus.data(raw);data.putInt("upgradable",1);
                raw.set(DataComponents.CUSTOM_DATA,CustomData.of(data));
                var origin=owner.blockPosition();
                for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++){
                    boolean wall=Math.abs(x)==6||Math.abs(z)==6;
                    for(int y=wall?0:-1;y<=(wall?4:20);y++){
                        var cell=origin.offset(x,y,z);
                        if(wall||y==-1||!f.level.getBlockState(cell).isAir())f.set(cell,Blocks.AIR.defaultBlockState());
                    }
                }
                owner.setShiftKeyDown(true);
                var roof=origin.above(5);
                var top=origin.offset(5,20,5);
                f.set(roof,Blocks.OAK_PLANKS.defaultBlockState());
                // Leave room for the first two waves even when a diagonal reaches this corner.
                var protectedRoof=top.below(3);
                f.set(protectedRoof,Blocks.BEDROCK.defaultBlockState());
                f.set(top,Blocks.GLASS.defaultBlockState());
                f.set(top.above(),Blocks.GLASS.defaultBlockState());
                int height=6;
                for(var block:java.util.List.of(Blocks.GLASS,Blocks.SNOW_BLOCK,Blocks.SNOW,Blocks.POWDER_SNOW,
                        Blocks.ICE,Blocks.PACKED_ICE,Blocks.BLUE_ICE,Blocks.WATER))f.set(origin.above(height++),block.defaultBlockState());
                var region=new AABB(origin.above(9)).inflate(1,5,1);
                require(f.level.getEntitiesOfClass(ItemEntity.class,region).isEmpty(),"isolated loot witness");
                var rules=f.level.getGameRules();
                boolean previous=rules.get(GameRules.BLOCK_DROPS);
                try{
                    rules.set(GameRules.BLOCK_DROPS,true,game.server());
                    mana.set(owner,cost-1);
                    require(!items.wands().use(owner,hand)&&!wand.meditating(owner)&&mana.get(owner)==cost-1
                            &&f.level.getBlockState(roof).is(Blocks.OAK_PLANKS)&&f.level.getBlockState(origin.below()).isAir(),
                            "insufficient mana preserves arena and balance");
                    mana.set(owner,2*cost);
                    f.client().packets().clear();
                    require(items.wands().use(owner,hand)&&wand.meditating(owner)&&mana.get(owner)==cost,
                            "begin blizzard for one cast");
                    require(!items.wands().use(owner,hand)&&mana.get(owner)==cost,"active trial cannot charge twice");
                    var breaks=SmokeVolumeChecks.flatten(f.client().packets()).stream()
                            .filter(p->p instanceof ClientboundLevelEventPacket e&&e.getType()==LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK)
                            .map(p->((ClientboundLevelEventPacket)p).getPos()).toList();
                    require(breaks.equals(java.util.List.of(roof)),"only actual drops produce break events: "+breaks);
                    var drops=f.level.getEntitiesOfClass(ItemEntity.class,region);
                    require(drops.size()==1&&drops.getFirst().getItem().is(Items.OAK_PLANKS)&&drops.getFirst().getItem().getCount()==1,
                            "one plank block dropped exactly once");
                    for(var pos:BlockPos.betweenClosed(origin.offset(-5,0,-5),top))
                        require(pos.equals(protectedRoof)?f.level.getBlockState(pos).is(Blocks.BEDROCK):f.level.getBlockState(pos).isAir(),
                                "clear snow paths around unbreakable roof "+pos);
                    require(f.level.getBlockState(top.above()).is(Blocks.GLASS),"ceiling above snow spawn untouched");
                    wand.tick();
                    require(wand.displays()==5,"first trial running");
                    wand.tick();
                    require(wand.displays()==5,"no new wave on second tick");
                    wand.tick();
                    require(wand.displays()==10,"next wave on third tick");
                    owner.setItemInHand(hand,ItemStack.EMPTY);wand.tick();
                    require(!wand.meditating(owner)&&wand.displays()==0&&LbcAcademy.trial(raw)&&mana.get(owner)==cost,
                            "unequipping cancels and clears flakes without refund");
                    owner.setItemInHand(hand,raw);
                    rules.set(GameRules.BLOCK_DROPS,false,game.server());
                    f.set(roof,Blocks.OAK_PLANKS.defaultBlockState());
                    f.set(top,Blocks.GLASS.defaultBlockState());
                    var slots=java.util.List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET);
                    var pieces=java.util.List.of("helmet","chestplate","leggings","boots");
                    try{
                        for(int i=0;i<slots.size();i++)owner.setItemSlot(slots.get(i),f.leaf("overload_"+pieces.get(i)));
                        mana.inventoryChanged(owner);mana.set(owner,0);
                        f.client().packets().clear();
                        require(mana.overloadArmor(owner)==15&&items.wands().use(owner,hand)&&wand.meditating(owner)
                                &&mana.get(owner)==-cost&&f.level.getBlockState(roof).isAir()
                                &&f.level.getBlockState(top).isAir(),"Overload pays one cast into debt, no drops, clear to spawn height");
                    }finally{
                        for(var slot:slots)owner.setItemSlot(slot,ItemStack.EMPTY);
                        mana.inventoryChanged(owner);mana.set(owner,cost*7);
                    }
                    require(SmokeVolumeChecks.flatten(f.client().packets()).stream().noneMatch(p->p instanceof ClientboundLevelEventPacket e
                            &&e.getType()==LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK),"disabled drops clear silently");
                }finally{
                    rules.set(GameRules.BLOCK_DROPS,previous,game.server());
                    f.level.getEntitiesOfClass(ItemEntity.class,region).forEach(f::discard);
                }
                wand.tick();
                require(wand.displays()==5&&f.level.getBlockState(origin.below()).is(Blocks.SNOW_BLOCK)
                        &&f.level.getBlockState(origin.offset(6,4,0)).is(Blocks.SNOW_BLOCK),"cross, floor and fifth wall layer");
                // Count real spawns. Divert each wave below and beyond the arena
                // after counting, so it cannot interrupt the cadence fixture.
                for(int age=0;age<=376;age++){
                    if(age!=0)wand.tick();
                    var fresh=f.level.getEntitiesOfClass(Display.BlockDisplay.class,new AABB(origin.above(20)).inflate(7),
                            b->!b.isRemoved()&&b.entityTags().contains("skywars2.snowferz"));
                    int count=fresh.size();
                    if(age<40)require(count==(age%2==0?5:0),"snowflake cadence "+age);
                    else if(age<160)require(age%10==0?count==33||count==44:count==0,"stripe cadence "+age);
                    else if(age<240)require(count==1,"one aimed block every tick "+age);
                    else require(count==((age-240)%34==0?117:0),"five walls at 34 tick intervals "+age);
                    for(var b:fresh)b.setPos(origin.getX()+8,origin.getY()-4,origin.getZ());
                }
                f.move(owner,at.add(7,0,0));wand.tick();
                require(!wand.meditating(owner)&&wand.displays()==0&&LbcAcademy.trial(raw),"left zone");
                // Place one real flake just outside the inset. The others are still at the ceiling.
                for(boolean floorContact:new boolean[]{false,true}){
                    f.move(owner,Vec3.atBottomCenterOf(origin));owner.setShiftKeyDown(true);mana.set(owner,2*cost);
                    require(items.wands().use(owner,hand)&&wand.meditating(owner),"begin interpolation trial");
                    wand.tick();
                    var flake=f.level.getEntitiesOfClass(Display.BlockDisplay.class,new AABB(origin.above(20)).inflate(7),
                            b->!b.isRemoved()&&b.entityTags().contains("skywars2.snowferz")).getFirst();
                    double head=owner.getBoundingBox().maxY;
                    if(floorContact){
                        f.move(owner,owner.position().add(origin.getX()+.09-owner.getBoundingBox().maxX,0,0));
                        flake.setPos(origin.getX(),origin.getY()+.01,origin.getZ());
                    }else flake.setPos(origin.getX(),head-.09,origin.getZ());
                    wand.tick();
                    require(wand.meditating(owner)&&!flake.isRemoved()&&flake.getY()<head-.1,
                            "no early hit inside the next server position or outer 0.09 margin");
                    if(floorContact){
                        require(flake.getY()==origin.getY()&&f.level.getBlockState(origin).isAir(),"final descent still visible");
                        f.move(owner,owner.position().add(.02,0,0)); // 0.11 overlap now touches the 0.8 cube.
                    }
                    wand.tick();
                    require(!wand.meditating(owner)&&wand.displays()==0&&LbcAcademy.trial(raw),
                            "delayed contact fails trial and clears helpers, landing="+floorContact);
                }
                for(int edge:new int[]{f.level.getMinY(),f.level.getMaxY()-1}){
                    int floor=Math.clamp(edge,f.level.getMinY()+1,f.level.getMaxY()-21);
                    var center=origin.atY(floor);
                    for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++){
                        boolean wall=Math.abs(x)==6||Math.abs(z)==6;
                        for(int y=wall?0:-1;y<=(wall?4:20);y++){
                            var cell=center.offset(x,y,z);
                            if(wall||y==-1||!f.level.getBlockState(cell).isAir())f.set(cell,Blocks.AIR.defaultBlockState());
                        }
                    }
                    f.set(center,Blocks.BEDROCK.defaultBlockState());
                    f.move(owner,Vec3.atBottomCenterOf(origin.atY(edge)));
                    owner.setShiftKeyDown(true);mana.set(owner,2*cost);
                    require(items.wands().use(owner,hand)&&wand.meditating(owner)&&mana.get(owner)==cost,"world edge admission and debit");
                    f.client().acknowledge();
                    wand.tick();
                    require(owner.blockPosition().getY()==floor&&!owner.blockPosition().equals(center)
                            &&f.level.getBlockState(center).is(Blocks.BEDROCK)&&wand.displays()==5
                            &&f.level.getBlockState(owner.blockPosition().below()).is(Blocks.SNOW_BLOCK),"safe full-height edge trial");
                    owner.setItemInHand(hand,ItemStack.EMPTY);wand.tick();owner.setItemInHand(hand,raw);
                    require(!wand.meditating(owner)&&wand.displays()==0,"boundary trial cleaned up");
                }
                f.move(owner,at.add(0,8,0));owner.setShiftKeyDown(false);
                // Exercise the actual promotion and scroll routes separately from survival.
                items.academy().ready(owner,hand,raw);
                var teacher=EntityTypes.INTERACTION.create(f.level,EntitySpawnReason.TRIGGERED);
                teacher.entityTags().add("magic_academy");teacher.setPos(owner.position().add(0,0,1.5));
                require(f.level.addFreshEntity(teacher),"teacher");f.own(teacher);
                require(items.academy().interact(owner,hand,teacher)&&owner.getMainHandItem().is(LbcWands.ACADEMY_SNOWFERZ)
                        &&LbcModeScroll.supports(game,owner.getMainHandItem()),"promotion and wheel admission");
                var expectedTier=Identifier.parse("lbc:tier_a");
                require(expectedTier.equals(owner.getMainHandItem().get(DataComponents.TOOLTIP_STYLE))
                        &&expectedTier.equals(LbcWands.ACADEMY_SNOWFERZ.getDefaultInstance().get(DataComponents.TOOLTIP_STYLE)),
                        "promoted and default Academy Snowferz tier A");
                f.discard(teacher);
                owner.setShiftKeyDown(true);
                mana.set(owner,0);
                require(LbcModeScroll.withSteps(1,()->items.wands().use(owner,hand))&&mana.get(owner)==0,"free mode two at zero mana");
                mana.set(owner,cost*7);
                owner.setShiftKeyDown(false);
                var wall=BlockPos.containing(owner.getEyePosition().add(0,0,4));
                for(int z=-4;z<=1;z++)for(int x=-2;x<=2;x++)for(int y=-2;y<=2;y++)f.set(wall.offset(x,y,z),Blocks.AIR.defaultBlockState());
                f.set(wall,Blocks.STONE.defaultBlockState());
                int before=mana.get(owner);
                require(items.wands().use(owner,hand)&&wand.activeStorms()==1&&mana.get(owner)==before-cost,"targeted cast");
                wand.stop();
                ringLifecycle(f);
                owner.setShiftKeyDown(true);
                require(LbcModeScroll.withSteps(1,()->items.wands().use(owner,hand)),"mode three");
                owner.setShiftKeyDown(false);
                before=mana.get(owner);
                require(items.wands().use(owner,hand)&&wand.blizzardTicks(owner)==120&&mana.get(owner)==before-cost,"six second cast");
                require(items.wands().use(owner,hand)&&wand.blizzardTicks(owner)==240&&mana.get(owner)==before-2*cost,"stacked duration");
                f.move(other,owner.position().add(0,0,6));
                wand.tick();
                require(wand.blizzardTicks(owner)==239&&items.frost().cold(other)==0,"blocked stream");
                var ice=wall.north();
                require(f.level.getBlockState(ice).is(Blocks.FROSTED_ICE),"bridge");
                f.level.setBlock(ice,Blocks.WATER.defaultBlockState(),2);
                require(f.level.getBlockState(ice).isAir(),"dry melt");
                wand.stop();
                f.set(wall,Blocks.AIR.defaultBlockState());
                require(items.wands().use(owner,hand),"unobstructed cast");
                wand.tick();require(items.frost().cold(other)==1,"one stack per tick");
            }finally{
                wand.stop();items.frost().clear(other);owner.setShiftKeyDown(false);
            }
            require(wand.displays()==0&&wand.blizzardTicks(owner)==0&&wand.debrisCount()==0,"cleanup");
        }
        SkyWars2.LOGGER.info("[check] PASS snowferz (loot, mana, staged rings, lift, snow support, terrain descent and void, cancelled trial, Academy promotion, scroll, three modes, occlusion, dry bridge)");
    }

    private static void ringLifecycle(WoolBucketChecks.Fixture f){
        var owner=f.owner;
        var wand=f.game.items().snowferz();
        var start=owner.position();
        // Isolate the slow aimed storm above the trial. It travels at most four blocks.
        f.move(owner,start.add(0,24,0));
        var target=BlockPos.containing(owner.getEyePosition().add(0,0,4));
        for(var pos:BlockPos.betweenClosed(target.offset(-7,-3,-7),target.offset(7,11,7))){
            if(pos.getY()==target.getY()-1)f.set(pos.immutable(),Blocks.BEDROCK.defaultBlockState());
            else if(!f.level.getBlockState(pos).isAir())f.set(pos.immutable(),Blocks.AIR.defaultBlockState());
        }
        f.set(target,Blocks.BEDROCK.defaultBlockState());
        require(f.game.items().wands().use(owner,InteractionHand.MAIN_HAND),"ring lifecycle cast");
        f.move(owner,start);
        var box=new AABB(target).inflate(14);
        for(int tick=0;tick<=400;tick++){
            if(tick>0)wand.tick();
            if(tick==7||tick==383){
                int count=wand.displays();
                f.pause();
                try{for(int j=0;j<4;j++)wand.tick();}finally{f.thaw();}
                require(wand.displays()==count,"ring animation paused with time");
            }
            if(tick>39&&tick<360)continue;
            var rings=f.level.getEntitiesOfClass(Display.ItemDisplay.class,box,
                    r->!r.isRemoved()&&r.entityTags().contains("skywars2.snowferz"));
            rings.sort(java.util.Comparator.comparingDouble(Display::getY));
            int first=tick<=361?1:2+(tick-362)/2;
            int top=Math.min(20,1+tick/2);
            require(rings.size()==top-first+1&&wand.displays()==rings.size(),"active rings on tick "+tick);
            for(int i=first;i<=top;i++){
                var stack=rings.get(i-first).getItemStack();
                require(Identifier.parse("lbc:snowferz_ring_"+(i<10?"0":"")+i).equals(stack.get(DataComponents.ITEM_MODEL)),
                        "bottom to top ring order "+tick);
                var caps=stack.get(DataComponents.CUSTOM_MODEL_DATA).colors();
                require((caps.get(0)==0xF8FEFA)==(i==top)&&(caps.get(1)==0xF8FEFA)==(i==first),
                        "only exposed caps skip neighbour masking "+tick);
            }
        }
        require(wand.activeStorms()==0&&wand.displays()==0,"natural completion at tick 400");
    }
}
