package me.skywars2.game;

import java.util.ArrayList;
import java.util.Arrays;
import me.skywars2.SkyWars2;
import me.skywars2.game.world.terrain.LbcCunny;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.AABB;

/** Opt-in loaded-entity stress: same-tick results, no deferred damage or production instrumentation. */
final class CunnySunSpawnPerformanceChecks {
    private CunnySunSpawnPerformanceChecks(){}
    static void run(GameController game,WoolBucketChecks.Fixture base,LbcCunny service){
        var owned=new ArrayList<ItemEntity>();
        var bounds=new AABB(base.home,base.home).inflate(200);
        int chunks=base.level.getChunkSource().getLoadedChunksCount();
        var terrain=base.level.getBlockState(base.owner.blockPosition().below());
        try{
            for(int kind=0;kind<5;kind++){
                var data=new CompoundTag();
                if(kind==0)data.putString("type","clock");
                else if(kind==1)data.putInt("transformable",1);
                else if(kind==2)data.putInt("transformable",2);
                else if(kind==3)data.putString("transformable","1");
                var probe=new ItemEntity(base.level,base.home.x+20,base.home.y+5,base.home.z,new ItemStack(Items.STICK));
                probe.setNeverPickUp();probe.getItem().set(DataComponents.CUSTOM_DATA,CustomData.of(data));
                require(base.level.addFreshEntity(probe),"publish protection semantics probe");owned.add(probe);
                probe.hurtServer(base.level,base.level.damageSources().lava(),100_000_000);
                require(probe.isRemoved()==(kind>=2),"string type presence and numeric transformable exactly retain native protection");
                if(!probe.isRemoved()){
                    probe.hurtServer(base.level,base.level.damageSources().fellOutOfWorld(),100_000_000);
                    require(probe.isRemoved(),"typed items still accept void damage");
                }
            }
            owned.clear();
            // Protected artifacts survive every fire contact and model persistent loot after map damage.
            var tag=new CompoundTag();tag.putInt("type",1);
            for(int i=0;i<64;i++)tag.putString("fixture_payload_"+i,"unchanged artifact data "+i);
            var stack=new ItemStack(Items.STICK);stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
            long publish=System.nanoTime();
            for(int i=0;i<4096;i++){
                var entity=new ItemEntity(base.level,base.home.x+20+(i%32)*.1,base.home.y+5+(i/1024),base.home.z+((i/32)%32)*.1,stack.copy());
                entity.setNoGravity(true);entity.setNeverPickUp();require(base.level.addFreshEntity(entity),"publish protected drop");owned.add(entity);
            }
            SkyWars2.LOGGER.info("[check] Sun perf 4096 protected drops fixture setup={}us",(System.nanoTime()-publish)/1000);
            measure("4096 protected drops native query",()->base.level.getEntities((Entity)null,bounds,e->e.isAlive()&&!e.isRemoved()));
            measure("4096 protected drops full damage",service.suns()::tickDamage);
            require(owned.stream().noneMatch(Entity::isRemoved),"protected drops survive all same-tick native hits");
            for(var entity:owned)entity.discard();owned.clear();
            for(int i=0;i<4096;i++){
                var entity=new ItemEntity(base.level,base.home.x+20+(i%32)*.1,base.home.y+5+(i/1024),base.home.z+((i/32)%32)*.1,new ItemStack(Items.STICK));
                entity.setNoGravity(true);entity.setNeverPickUp();require(base.level.addFreshEntity(entity),"publish ordinary drop");owned.add(entity);
            }
            long first=System.nanoTime();service.suns().tickDamage();long elapsed=System.nanoTime()-first;
            require(owned.stream().allMatch(Entity::isRemoved),"all 4096 ordinary drops burn in the first damage pass");
            require(base.level.getChunkSource().getLoadedChunksCount()==chunks,"Sun never loads terrain chunks");
            require(base.level.getBlockState(base.owner.blockPosition().below()).equals(terrain),"Sun preserves native terrain");
            SkyWars2.LOGGER.info("[check] Sun perf 4096 ordinary drops first-result={}us removed=4096 queue=0 loadedChunks={}",elapsed/1000,chunks);
        }finally{for(var entity:owned)entity.discard();}
    }
    private static void measure(String label,Runnable operation){
        long[] times=new long[21];
        var management=java.lang.management.ManagementFactory.getThreadMXBean();
        var allocations=management instanceof com.sun.management.ThreadMXBean bean&&bean.isThreadAllocatedMemorySupported()?bean:null;
        if(allocations!=null&&!allocations.isThreadAllocatedMemoryEnabled())allocations.setThreadAllocatedMemoryEnabled(true);
        long allocatedBefore=allocations==null?0:allocations.getThreadAllocatedBytes(Thread.currentThread().threadId());
        for(int i=0;i<times.length;i++){long start=System.nanoTime();operation.run();times[i]=(System.nanoTime()-start)/1000;}
        long allocated=allocations==null?-1:allocations.getThreadAllocatedBytes(Thread.currentThread().threadId())-allocatedBefore;
        long cold=times[0];Arrays.sort(times);
        SkyWars2.LOGGER.info("[check] Sun perf {} first={}us p50={}us p95={}us max={}us allocated={}bytes passes=21 queue=0",label,cold,times[10],times[19],times[20],allocated);
    }
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("Sun spawn performance: "+why);}
}
