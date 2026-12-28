package me.skywars2.game.items.wands;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class SnowferzStream {
    private static final TagKey<Block> AIRS=TagKey.create(Registries.BLOCK,Identifier.parse("minecraft:airs"));
    private static final Direction[] SIDES={Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST};
    private static final ItemParticleOption SNOW=new ItemParticleOption(ParticleTypes.ITEM,Items.SNOWBALL);
    private final LbcSnowferz host;
    final Map<ServerPlayer,Integer> remaining=new HashMap<>();
    private record Sheet(ServerLevel level,BlockPos pos,int until){}
    private final ArrayDeque<Sheet> decay=new ArrayDeque<>();
    private final Map<ServerLevel,Map<BlockPos,Sheet>> bridges=new HashMap<>();
    private final Map<BlockPos,BlockHitResult> contacts=new LinkedHashMap<>();
    private int clock;

    SnowferzStream(LbcSnowferz host){this.host=host;}
    boolean dryMelt(ServerLevel level,BlockPos pos){
        var cells=bridges.get(level);
        return cells!=null&&cells.containsKey(pos)&&level.getBlockState(pos).is(Blocks.FROSTED_ICE);
    }
    void replaced(ServerLevel level,BlockPos pos){
        var cells=bridges.get(level);
        if(cells!=null)cells.remove(pos);
    }
    private void expire(Sheet sheet){
        var level=sheet.level;var pos=sheet.pos;
        var cells=bridges.get(level);
        if(cells!=null&&cells.remove(pos,sheet)&&LbcSnowferz.resident(level,pos)&&level.getBlockState(pos).is(Blocks.FROSTED_ICE))
            level.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
    }
    void stop(){
        remaining.clear();
        while(!decay.isEmpty())expire(decay.remove());
        bridges.clear();contacts.clear();
    }
    void tick(){
        clock++;
        while(!decay.isEmpty()&&decay.peek().until<=clock)expire(decay.remove());
        if(remaining.isEmpty())return;
        var it=remaining.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();var owner=entry.getKey();
            if(!host.active(owner,owner.level())){it.remove();continue;}
            if(host.game.items().timeStop().stopped(owner.level()))continue;
            if(host.game.items().magic().suppressed(owner)){it.remove();continue;}
            emit(owner);
            int next=entry.getValue()-1;
            if(next==0)it.remove();else entry.setValue(next);
        }
    }
    private static boolean empty(ServerLevel level,BlockPos pos){
        var state=level.getBlockState(pos);
        return state.isAir()||state.is(AIRS)&&state.canBeReplaced()&&!state.liquid()&&state.getCollisionShape(level,pos).isEmpty();
    }
    private void contact(ServerLevel level,BlockHitResult hit){
        var d=hit.getDirection();var p=hit.getLocation().add(d.getStepX()/16.,d.getStepY()/16.,d.getStepZ()/16.);
        level.sendParticles(SNOW,p.x,p.y,p.z,2,.02,.02,.02,.04);
        for(var side:SIDES){
            var cell=hit.getBlockPos().relative(side);
            if(!LbcSnowferz.resident(level,cell)||!empty(level,cell)||!empty(level,cell.below()))continue;
            if(!level.setBlock(cell,Blocks.FROSTED_ICE.defaultBlockState(),Block.UPDATE_CLIENTS))continue;
            var sheet=new Sheet(level,cell,clock+120);
            bridges.computeIfAbsent(level,k->new HashMap<>()).put(cell,sheet);
            decay.add(sheet);
        }
    }
    private static BlockHitResult clip(ServerPlayer owner,Vec3 start,Vec3 end){
        return owner.level().clip(new ClipContext(start,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,owner));
    }
    private static Vec3 closest(AABB b,Vec3 p){
        return new Vec3(Math.clamp(p.x,b.minX,b.maxX),Math.clamp(p.y,b.minY,b.maxY),Math.clamp(p.z,b.minZ,b.maxZ));
    }
    private static boolean reaches(ServerPlayer owner,Vec3 origin,Vec3 axis,AABB box){
        double t=Math.clamp(box.getCenter().subtract(origin).dot(axis),0.,15.);
        Vec3 point=closest(box,origin.add(axis.scale(t)));
        // Closest point on a finite cylinder, including grazing tall entities.
        for(int i=0;i<3;i++){
            t=Math.clamp(point.subtract(origin).dot(axis),0.,15.);
            point=closest(box,origin.add(axis.scale(t)));
        }
        var offset=point.subtract(origin.add(axis.scale(t)));
        if(offset.lengthSqr()>1||Math.abs(offset.dot(axis))>.01)return false;
        Vec3 from=origin.add(offset);
        return clip(owner,origin,from).getType()==HitResult.Type.MISS&&clip(owner,from,point).getType()==HitResult.Type.MISS;
    }
    private void emit(ServerPlayer owner){
        var level=owner.level();var origin=owner.getEyePosition();var look=owner.getLookAngle();
        var axis=look.scale(15);
        var bounds=new AABB(origin,origin.add(axis)).inflate(1);
        // All rays stay inside this small prism. Never load a remote chunk for a cast.
        for(int x=(int)Math.floor(bounds.minX)>>4;x<=((int)Math.floor(bounds.maxX)>>4);x++)
            for(int z=(int)Math.floor(bounds.minZ)>>4;z<=((int)Math.floor(bounds.maxZ)>>4);z++)
                if(level.getChunkSource().getChunkNow(x,z)==null)return;
        var items=host.game.items();
        for(var e:level.getEntitiesOfClass(LivingEntity.class,bounds,e->items.wands().target(owner,e))){
            if(reaches(owner,origin,look,e.getBoundingBox()))items.frost().addCold(e,owner,1);
        }
        var right=look.cross(Math.abs(look.y)>.99?new Vec3(1,0,0):new Vec3(0,1,0)).normalize();
        var up=right.cross(look);
        // Fixed work per stream: 13 parallel traces, only the frontmost face of each column.
        // Defer all mutations until tracing is complete so ice created now cannot propagate recursively.
        contacts.clear();
        for(int x=-2;x<=2;x++)for(int y=-2;y<=2;y++){
            if(x*x+y*y>4)continue;
            var from=origin.add(right.scale(x*.49)).add(up.scale(y*.49));
            if((x!=0||y!=0)&&clip(owner,origin,from).getType()!=HitResult.Type.MISS)continue;
            var hit=clip(owner,from,from.add(axis));
            if(hit.getType()==HitResult.Type.BLOCK)contacts.putIfAbsent(hit.getBlockPos(),hit);
            level.sendParticles(ParticleTypes.SNOWFLAKE,from.x,from.y,from.z,0,look.x,look.y,look.z,2);
        }
        for(var hit:contacts.values())contact(level,hit);
    }
}
