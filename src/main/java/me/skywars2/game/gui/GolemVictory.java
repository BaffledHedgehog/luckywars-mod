package me.skywars2.game.gui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import me.skywars2.game.GameController;
import me.skywars2.game.world.maps.MapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Snapshot the initial fountains once. The fountain's own actors never become new emitters. */
public final class GolemVictory {
    public static final int TICKS=300;
    private static final int MAX_SHOTS=20, MAX_PARTICLE_BURSTS=48, MAX_ACTORS=360;
    private static final BlockState[] PALETTE={
            Blocks.WOOL.pick(DyeColor.BROWN).defaultBlockState(),
            Blocks.DYED_TERRACOTTA.pick(DyeColor.BROWN).defaultBlockState(),
            Blocks.CONCRETE.pick(DyeColor.BROWN).defaultBlockState(),
            Blocks.CONCRETE_POWDER.pick(DyeColor.BROWN).defaultBlockState(),
            Blocks.DIRT.defaultBlockState(),Blocks.COARSE_DIRT.defaultBlockState()
    };
    private static final BlockParticleOption PARTICLE=new BlockParticleOption(ParticleTypes.DUST_PILLAR,PALETTE[0]);
    private final GameController game;
    private final List<Vec3> origins=new ArrayList<>();
    private final List<Ball> shots=new ArrayList<>();
    private final List<FallingBlockEntity> debris=new ArrayList<>();
    private final CompoundTag[] templates=new CompoundTag[PALETTE.length];
    private ServerLevel level;
    private int age,particleIndex,shotIndex;

    public GolemVictory(GameController game){this.game=game;}

    public void start(){
        stop();
        level=game.maps().level();
        if(level==null)return;
        // Include invisible chest markers and spawn positions even after the map removes
        // the original spawn markers. A pile of drops in one cell shares one fountain.
        var points=new LinkedHashMap<BlockPos,Vec3>();
        for(var spawn:game.maps().spawns())add(points,spawn.position());
        for(var entity:level.getAllEntities())if(!entity.isRemoved())add(points,entity.position());
        origins.addAll(points.values());
        for(int i=0;i<templates.length;i++){
            var data=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,level.registryAccess());
            data.store("BlockState",BlockState.CODEC,PALETTE[i]);
            data.putInt("Time",1);
            data.putBoolean("DropItem",false);
            data.putBoolean("HurtEntities",false);
            templates[i]=data.buildResult();
        }
    }

    private void add(LinkedHashMap<BlockPos,Vec3> points,Vec3 at){
        var pos=BlockPos.containing(at);
        if(!inside(level,pos)||points.containsKey(pos))return;
        // Map chest markers can be embedded in the chest itself.
        points.put(pos,level.getBlockState(pos).getCollisionShape(level,pos).isEmpty()
                ?at.add(0,.1,0):new Vec3(at.x,pos.getY()+1.05,at.z));
    }

    private static boolean inside(ServerLevel level,BlockPos pos){
        return MapManager.insideArena(pos)&&pos.getY()>=level.getMinY()&&pos.getY()<=level.getMaxY()
                &&level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)!=null;
    }

    public void tick(){
        if(level==null)return;
        if(game.stage()!=GameController.Stage.ENDING||level!=game.maps().level()||age>=TICKS){stop();return;}
        shots.removeIf(Entity::isRemoved);
        debris.removeIf(Entity::isRemoved);
        double speed=2.0*age++/(TICKS-1);
        int size=origins.size();
        int bursts=Math.min(size,MAX_PARTICLE_BURSTS);
        for(int i=0;i<bursts;i++){
            var at=origins.get(particleIndex++);
            if(particleIndex==size)particleIndex=0;
            // Same vertical TerrainParticle provider as LbcUltraponos.pulse.
            level.sendParticles(PARTICLE,at.x,at.y,at.z,Math.min(60,384/bursts),0,0,0,0,speed,0,
                    ClientboundLevelParticlesPacket.RandomizationType.ALTERNATIVE);
        }
        // Reserve all three falling actors before admitting a shot. The limit survives
        // simultaneous impacts and long flights at the end of the effect.
        int count=Math.min(size,Math.min(MAX_SHOTS,(MAX_ACTORS-debris.size())/3-shots.size()));
        for(int i=0;i<count;i++){
            var at=origins.get(shotIndex++);
            if(shotIndex==size)shotIndex=0;
            if(!inside(level,BlockPos.containing(at)))continue;
            var shot=new Ball(level);
            shot.setPos(at);
            shot.setDeltaMovement(motion(level.getRandom(),speed));
            game.items().markCurrentItemEpoch(shot);
            if(level.addFreshEntity(shot))shots.add(shot);
            else shot.discard();
        }
    }

    private static Vec3 motion(RandomSource random,double y){
        return new Vec3(random.nextDouble()-.5,y,random.nextDouble()-.5);
    }

    private final class Ball extends Snowball {
        Ball(ServerLevel world){
            super(EntityTypes.SNOWBALL,world);
            var stack=new ItemStack(Items.SNOWBALL);
            stack.set(DataComponents.ITEM_MODEL,Identifier.parse("lbc:poop_ball"));
            setItem(stack);
        }
        @Override public boolean shouldBeSaved(){return false;}
        @Override protected boolean canHitEntity(Entity target){return false;}
        @Override public void tick(){
            var world=GolemVictory.this.level;
            if(world==null||world!=level()||!inside(world,BlockPos.containing(position().add(getDeltaMovement())))){
                discard();return;
            }
            super.tick();
        }
        @Override protected void onHit(HitResult hit){
            if(hit instanceof BlockHitResult block && !isRemoved() && level()==GolemVictory.this.level
                    &&game.stage()==GameController.Stage.ENDING)impact(block);
            discard();
        }
    }

    private void impact(BlockHitResult hit){
        var center=hit.getBlockPos();
        var random=level.getRandom();
        for(var pos:BlockPos.betweenClosed(center.offset(-1,-1,-1),center.offset(1,1,1))){
            if(!inside(level,pos))continue;
            var old=level.getBlockState(pos);
            if(old.isAir()||old.getDestroySpeed(level,pos)<0)continue;
            int index=random.nextInt(PALETTE.length);
            // Do not turn the underside of an island into extra uncontrolled falling blocks.
            if(index==3&&level.getBlockState(pos.below()).canBeReplaced())index=2;
            level.setBlock(pos.immutable(),PALETTE[index],Block.UPDATE_CLIENTS|Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        }
        var at=hit.getLocation();
        for(int i=0;i<3;i++){
            var block=new FallingBlockEntity(EntityTypes.FALLING_BLOCK,level){
                @Override public boolean shouldBeSaved(){return false;}
                @Override public void tick(){
                    var world=GolemVictory.this.level;
                    if(world==null||world!=level()||tickCount>64||!inside(world,BlockPos.containing(position().add(getDeltaMovement())))){
                        discard();return;
                    }
                    super.tick();
                }
            };
            block.load(TagValueInput.create(ProblemReporter.DISCARDING,level.registryAccess(),templates[random.nextInt(templates.length)]));
            block.setPos(at);
            block.setDeltaMovement(motion(random,.2+random.nextDouble()*.5));
            game.items().markCurrentItemEpoch(block);
            if(level.addFreshEntity(block))debris.add(block);
            else block.discard();
        }
    }

    public void stop(){
        level=null;
        for(var actor:shots)if(!actor.isRemoved())actor.discard();
        for(var actor:debris)if(!actor.isRemoved())actor.discard();
        shots.clear();
        debris.clear();
        origins.clear();
        java.util.Arrays.fill(templates,null);
        age=particleIndex=shotIndex=0;
    }
}
