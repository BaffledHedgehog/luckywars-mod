package me.skywars2.game;

import me.skywars2.SkyWars2;
import me.skywars2.game.academy.LbcAcademy;
import me.skywars2.game.items.gadgets.LbcModeScroll;
import me.skywars2.game.items.wands.LbcFartus;
import me.skywars2.game.items.wands.LbcWands;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueOutput;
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
            var at=Vec3.atCenterOf(BlockPos.containing(f.home)).add(0,14.5,0);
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
                f.set(ground,Blocks.ICE.defaultBlockState());
                require(items.wands().use(owner,hand)&&mana.get(owner)==cost*9&&wand.displays()==20,"debit and twenty rings");
                var rings=f.level.getEntitiesOfClass(Display.ItemDisplay.class,owner.getBoundingBox().inflate(14),
                        ring->ring.entityTags().contains("skywars2.snowferz"));
                require(rings.size()==20,"ring display count");
                for(var ring:rings){
                    var tag=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,f.level.registryAccess());
                    ring.saveWithoutId(tag);
                    var light=tag.buildResult().getCompoundOrEmpty("brightness");
                    require(light.getIntOr("block",-1)==15&&light.getIntOr("sky",-1)==15,"ring brightness override");
                }
                for(int i=0;i<4;i++)wand.tick();
                require(f.level.getBlockState(ground).is(Blocks.ICE),"lift cadence");
                wand.tick();
                require(f.level.getBlockState(ground).isAir()&&wand.displays()==21,"one physical lift");
                wand.forget(owner);
                require(wand.displays()==1&&wand.debrisCount()==1,"detached debris survives cancellation");
                wand.stop();

                // A failed attempt must neither promote the item nor leave falling helpers.
                var data=LbcFartus.data(raw);data.putInt("upgradable",1);
                raw.set(DataComponents.CUSTOM_DATA,CustomData.of(data));
                var origin=owner.blockPosition();
                for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++){
                    boolean wall=Math.abs(x)==6||Math.abs(z)==6;
                    for(int y=wall?0:-1;y<5;y++){
                        var cell=origin.offset(x,y,z);
                        if(wall||y==-1||!f.level.getBlockState(cell).isAir())f.set(cell,Blocks.AIR.defaultBlockState());
                    }
                }
                owner.setShiftKeyDown(true);
                require(items.wands().use(owner,hand)&&wand.meditating(owner),"begin blizzard");
                wand.tick();
                require(wand.displays()==5&&f.level.getBlockState(origin.below()).is(Blocks.SNOW_BLOCK)
                        &&f.level.getBlockState(origin.offset(6,4,0)).is(Blocks.SNOW_BLOCK),"cross, floor and fifth wall layer");
                f.move(owner,at.add(7,0,0));wand.tick();
                require(!wand.meditating(owner)&&wand.displays()==0&&LbcAcademy.trial(raw),"left zone");
                f.move(owner,at.add(0,8,0));owner.setShiftKeyDown(false);
                // Exercise the actual promotion and scroll routes separately from survival.
                items.academy().ready(owner,hand,raw);
                var teacher=EntityTypes.INTERACTION.create(f.level,EntitySpawnReason.TRIGGERED);
                teacher.entityTags().add("magic_academy");teacher.setPos(owner.position().add(0,0,1.5));
                require(f.level.addFreshEntity(teacher),"teacher");f.own(teacher);
                require(items.academy().interact(owner,hand,teacher)&&owner.getMainHandItem().is(LbcWands.ACADEMY_SNOWFERZ)
                        &&LbcModeScroll.supports(game,owner.getMainHandItem()),"promotion and wheel admission");
                f.discard(teacher);
                owner.setShiftKeyDown(true);
                require(LbcModeScroll.withSteps(1,()->items.wands().use(owner,hand)),"mode two");
                owner.setShiftKeyDown(false);
                var wall=BlockPos.containing(owner.getEyePosition().add(0,0,4));
                for(int z=-4;z<=1;z++)for(int x=-2;x<=2;x++)for(int y=-2;y<=2;y++)f.set(wall.offset(x,y,z),Blocks.AIR.defaultBlockState());
                f.set(wall,Blocks.STONE.defaultBlockState());
                int before=mana.get(owner);
                require(items.wands().use(owner,hand)&&wand.activeStorms()==1&&mana.get(owner)==before-cost,"targeted cast");
                wand.stop();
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
        SkyWars2.LOGGER.info("[check] PASS snowferz (loot, mana, lift, cancelled trial, Academy promotion, scroll, three modes, occlusion, dry bridge)");
    }
}
