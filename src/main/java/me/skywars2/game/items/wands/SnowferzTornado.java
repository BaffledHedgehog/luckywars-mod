package me.skywars2.game.items.wands;

import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.List;
import me.skywars2.game.players.attributes.PlayerForces;
import me.skywars2.game.world.maps.MapManager.BlockSnapshot;
import me.skywars2.mixin.projectiles.WandProjectileMixin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class SnowferzTornado {
    private static final int MOVE_FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS
            |Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS|Block.UPDATE_SKIP_ON_PLACE;
    // Keep the lifted inventory inside its snapshot, but let snow, supports and
    // redstone see the vacated cell through normal neighbour and shape updates.
    private static final int LIFT_FLAGS=Block.UPDATE_ALL|Block.UPDATE_SUPPRESS_DROPS
            |Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS|Block.UPDATE_SKIP_ON_PLACE;
    private static final double GRAVITY=.04;
    private static final int RING_COUNT=20, LIFETIME=400, RING_TICKS=2;
    // The existing ice side tint draws the whole face, without hiding the
    // portion that normally overlaps an adjacent ring.
    private static final int EXPOSED_CAP=0xF8FEFA;
    final LbcSnowferz host;
    final ServerPlayer owner;
    final ServerLevel level;
    Vec3 at;
    private final Vec3 step;
    private int age;
    private long started;
    private final Display.ItemDisplay[] rings=new Display.ItemDisplay[RING_COUNT];
    private final List<Debris> ascending=new ArrayList<>();

    SnowferzTornado(LbcSnowferz host,ServerPlayer owner,Vec3 at,Vec3 step){
        this.host=host;this.owner=owner;level=owner.level();this.at=at;this.step=step;
    }
    private Vec3 center(int i){
        double angle=Math.toRadians(6.9*age)-i*.28,r=.04+i*.012;
        return at.add(Math.cos(angle)*r,.25+.5*i,Math.sin(angle)*r);
    }
    // At 2400 ticks all three angular rates have completed whole turns. Vanilla
    // GameTime wraps at 24000. Two cap tints send the epoch once per cast so
    // the pack can mask just the area shared with each adjacent rotating box.
    private float yaw(int i){return (float)(i*25+age*(25.05-1.05*i));}
    private ItemStack ringStack(int i,int first,int limit){
        var stack=new ItemStack(Items.STICK);
        stack.set(DataComponents.ITEM_MODEL,Identifier.parse("lbc:snowferz_ring_"+(i<9?"0":"")+(i+1)));
        int epoch=Math.floorMod(started,2400);
        int top=((208+2*i)<<16)|((208+epoch/50)<<8)|(206+epoch%50);
        stack.set(DataComponents.CUSTOM_MODEL_DATA,new CustomModelData(List.of(),List.of(),List.of(),
                List.of(i+1==limit?EXPOSED_CAP:top,i==first?EXPOSED_CAP:top+0x10000)));
        return stack;
    }
    boolean begin(){
        started=level.getGameTime();
        return updateRings(false);
    }
    private boolean updateRings(boolean resumed){
        // Cast age stops with time. Ring 0 appears at age 0, ring 19 at 38.
        // Remove the bottom at 362 and the last ring on the final gameplay tick.
        int first=Math.max(0,age-(LIFETIME-RING_COUNT*RING_TICKS))/RING_TICKS;
        int limit=Math.min(RING_COUNT,1+age/RING_TICKS);
        boolean shrinking=first>0&&rings[first-1]!=null;
        if(shrinking){
            host.discard(rings[first-1]);
            rings[first-1]=null;
        }
        boolean growing=rings[limit-1]==null;
        for(int i=first;i<limit;i++){
            var ring=rings[i];
            if(ring==null){
                ring=new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY,level);
                ring.setItemStack(ringStack(i,first,limit));
                ring.setYRot(yaw(i));
                ring.setItemTransform(ItemDisplayContext.NONE);
                ring.setBrightnessOverride(new net.minecraft.util.Brightness(15,15));
                ring.setTransformation(new Transformation(new Vector3f(),new Quaternionf(),new Vector3f(2),new Quaternionf()));
                if(!host.spawn(ring,center(i)))return false;
                rings[i]=ring;
            }else{
                if(ring.isRemoved())return false;
                // Refresh only the cap touching the changed boundary, or the epoch after a pause.
                if(resumed||growing&&i==limit-2||shrinking&&i==first)ring.setItemStack(ringStack(i,first,limit));
                ring.setPos(center(i));ring.setYRot(yaw(i));
            }
        }
        return true;
    }
    boolean tick(){
        if(!host.active(owner,level))return false;
        if(host.game.items().timeStop().stopped(level))return true;
        at=at.add(step);
        var base=BlockPos.containing(at);
        if(!LbcSnowferz.resident(level,base)||host.game.items().magic().suppressedAt(level,at))return false;
        double before=at.y;
        descend(base);
        if(at.y!=before&&host.game.items().magic().suppressedAt(level,at))return false;
        age++;
        boolean resumed=level.getGameTime()-started>age+1;
        if(resumed)started=level.getGameTime()-age;
        if(!updateRings(resumed))return false;
        vortex();
        if(age%5==0)lift();
        for(int i=ascending.size()-1;i>=0;i--){
            var block=ascending.get(i);
            if(block.display.isRemoved()){ascending.remove(i);host.discard(block.display);}
            else if(block.ascend()){ascending.remove(i);block.launch();host.debris.add(block);}
        }
        return age<LIFETIME;
    }
    private void descend(BlockPos base){
        int x=base.getX(),z=base.getZ();
        var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null)return;
        // Empty sky islands have no floor. Never follow the heightmap's
        // minY sentinel into the void or a roof above us in a covered passage.
        int top=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15);
        // The base can be partway inside the first cell of a new ledge.
        // Include that cell in the downward search even when a roof hides it.
        int ceiling=(int)Math.ceil(at.y);
        if(top>=ceiling){
            var cursor=new BlockPos.MutableBlockPos();
            for(top=Math.min(ceiling-1,level.getMaxY()-1);top>=level.getMinY();top--){
                if(chunk.getSection(chunk.getSectionIndex(top)).hasOnlyAir()){top&=~15;continue;}
                if(!chunk.getBlockState(cursor.set(x,top,z)).isAir())break;
            }
        }
        if(top>=level.getMinY()&&at.y>top+2)at=at.add(0,-Math.min(.1,at.y-top-2),0);
    }
    void end(boolean spill){
        for(var ring:rings)if(ring!=null)host.discard(ring);
        java.util.Arrays.fill(rings,null);
        // Suppression kills the magic, never the material already torn from the world.
        if(spill)host.debris.addAll(ascending);
        ascending.clear();
    }
    private void vortex(){
        var items=host.game.items();
        var area=new AABB(at,at.add(0,10,0)).inflate(4,0,4);
        for(var entity:level.getEntities((net.minecraft.world.entity.Entity)null,area,
                candidate->candidate instanceof Projectile||candidate instanceof LivingEntity&&items.wands().validTarget(candidate))){
            if(entity instanceof Projectile shot){
                if(!shot.isRemoved()&&!shot.isPassenger()&&!(shot instanceof AbstractArrow arrow
                        &&((WandProjectileMixin.ArrowAccess)arrow).skywars2$isInGround()))spiral(shot);
                continue;
            }
            var e=(LivingEntity)entity;
            double dx=at.x-e.getX(),dz=at.z-e.getZ(),d=Math.sqrt(dx*dx+dz*dz);
            if(d>=4)continue;
            Vec3 impulse;
            if(d<.24){
                double a=owner.getRandom().nextDouble()*Math.PI*2;
                impulse=new Vec3(Math.sin(a),1.45,Math.cos(a)).subtract(e.getDeltaMovement());
            }else{
                // Metasola type 3 normalized radial/tangential impulse, reduced fivefold at the rim.
                double f=(.7/5)*(1+.5*(1-d/4));
                impulse=new Vec3((dx*.08+dz*.074)/d,.08,(dz*.08-dx*.074)/d).scale(f);
            }
            if(e instanceof ServerPlayer p)PlayerForces.add(p,impulse);
            else{e.setDeltaMovement(e.getDeltaMovement().add(impulse));e.needsSync=true;e.syncVelocity=true;}
            if(e!=owner)items.indirectKills().displaced(e,owner);
        }
    }
    // Steer the actual projectile, never its display or a storm's ring. A chord
    // toward the next orbit point keeps even fast arrows in the funnel while
    // preserving vanilla swept collisions, ownership and impact handling.
    private void spiral(Projectile shot){
        double x=shot.getX()-at.x,z=shot.getZ()-at.z,r2=x*x+z*z;
        if(r2>=16)return;
        double radius=Math.sqrt(r2);
        double orbit=.65+.075*Math.clamp(shot.getY()-at.y,0,10);
        double next=orbit+.32*(radius-orbit);
        double ax=radius<.001?1:x/radius,az=radius<.001?0:z/radius;
        // 45 degrees per tick, with a gentle upward escape at the top.
        double k=next*Math.sqrt(.5);
        shot.setDeltaMovement((ax-az)*k-x+step.x,.20,(ax+az)*k-z+step.z);
        shot.needsSync=true;
        shot.syncVelocity=true;
    }
    private void lift(){
        // Share the original one-block budget. Alternate priority so a solid wall
        // never starves the floor, or a continuous floor the rest of the funnel.
        boolean floorFirst=age%10!=0;
        var pos=floorFirst?groundBlock():funnelBlock();
        if(pos==null)pos=floorFirst?funnelBlock():groundBlock();
        if(pos==null)return;
        var snapshot=host.game.maps().snapshot(level,pos);
        var piece=new Debris(snapshot,Vec3.atCenterOf(pos));
        if(!host.spawn(piece.display,piece.pos))return;
        host.game.maps().restoreSnapshot(level,pos,BlockSnapshot.air(),LIFT_FLAGS);
        if(!level.getBlockState(pos).isAir()){host.discard(piece.display);return;}
        level.levelEvent(2001,pos,Block.getId(snapshot.state()));
        ascending.add(piece);
    }
    private boolean liftable(BlockPos pos){
        if(!LbcSnowferz.resident(level,pos))return false;
        var state=level.getBlockState(pos);
        return !state.isAir()&&!state.liquid()&&state.getDestroySpeed(level,pos)>=0;
    }
    private BlockPos groundBlock(){
        var base=BlockPos.containing(at.x,Math.ceil(at.y),at.z);
        int start=owner.getRandom().nextInt(9);
        for(int depth=1;depth<=3;depth++)for(int k=0;k<9;k++){
            int n=(start+k)%9;
            var pos=base.offset(n%3-1,-depth,n/3-1);
            if(liftable(pos))return pos;
        }
        return null;
    }
    private BlockPos funnelBlock(){
        var cursor=new BlockPos.MutableBlockPos();
        // All twenty collision slices stay active throughout the visual transitions.
        int start=owner.getRandom().nextInt(RING_COUNT);
        for(int n=0;n<RING_COUNT;n++){
            int i=(start+n)%RING_COUNT;
            var ring=rings[i];
            var c=ring==null?center(i):ring.position();
            double angle=Math.toRadians(ring==null?yaw(i):ring.getYRot()),cos=Math.cos(angle),sin=Math.sin(angle);
            double half=.1*(i+1),projection=Math.abs(cos)+Math.abs(sin);
            double reach=half*projection,localReach=half+.5*projection;
            // Each rotating half-block-high square intersects at most two rows.
            // Bounds test world axes, then project the unit cell onto both ring
            // axes to exclude empty corners of its enclosing box.
            for(int x=(int)Math.floor(c.x-reach);x<c.x+reach;x++)
                for(int z=(int)Math.floor(c.z-reach);z<c.z+reach;z++){
                    double dx=x+.5-c.x,dz=z+.5-c.z;
                    if(Math.abs(dx*cos+dz*sin)>=localReach||Math.abs(dz*cos-dx*sin)>=localReach)continue;
                    for(int y=(int)Math.floor(c.y-.25);y<c.y+.25;y++)
                        if(liftable(cursor.set(x,y,z)))return cursor.immutable();
                }
        }
        return null;
    }

    final class Debris {
        final Display.BlockDisplay display=new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY,level);
        final BlockSnapshot snapshot;
        Vec3 pos,velocity=Vec3.ZERO;
        double angle;
        int spin,flight;
        Debris(BlockSnapshot snapshot,Vec3 pos){
            this.snapshot=snapshot;this.pos=pos;
            angle=Math.atan2(pos.z-at.z,pos.x-at.x);
            // Enter the accelerating orbit at the contact height, without
            // sweeping a block from the crown back down through the entire storm.
            spin=Math.clamp((int)Math.round((pos.y-at.y-.45)*74/9.65),0,74);
            display.setBlockState(snapshot.state());rotate();
        }
        void rotate(){
            var q=new Quaternionf().rotationXYZ(spin*.103f,spin*.157f,spin*.072f);
            display.setTransformation(new Transformation(new Vector3f(-.5f,-.5f,-.5f).rotate(q),q,new Vector3f(1),new Quaternionf()));
            display.setTransformationInterpolationDelay(0);
        }
        boolean ascend(){
            double fraction=spin/74.,r=.46+fraction*1.6;
            angle+=.095+.49*fraction;
            var next=at.add(r*Math.cos(angle),.45+fraction*9.65+.24*Math.sin(spin*.28),r*Math.sin(angle));
            velocity=next.subtract(pos).scale(Math.min(1,.17+spin*.065));
            advance(pos.add(velocity));
            return spin>=75;
        }
        void launch(){
            Vec3 target=null;double nearest=32*32;
            for(var e:level.getEntitiesOfClass(LivingEntity.class,display.getBoundingBox().inflate(32),
                    e->(e instanceof ServerPlayer||e instanceof Enemy)&&host.game.items().wands().target(owner,e))){
                var center=e.getBoundingBox().getCenter();double d=center.distanceToSqr(pos);
                if(d<nearest){nearest=d;target=center;}
            }
            if(target==null){velocity=velocity.add(0,.35,0);return;}
            var delta=target.subtract(pos);
            // Position first, then gravity. Solve the discrete parabola at integer tick n.
            int n=(int)Math.ceil(Math.max(34,Math.max(Math.sqrt(nearest)*1.25,10+Math.sqrt(2*Math.max(0,-delta.y)/GRAVITY))));
            velocity=delta.scale(1./n).add(0,GRAVITY*(n-1)/2,0);
        }
        boolean advance(Vec3 next){
            boolean contact=false;
            var sweep=new AABB(pos,next).inflate(.5);
            for(var e:level.getEntitiesOfClass(LivingEntity.class,sweep,e->host.game.items().wands().target(owner,e))){
                var box=e.getBoundingBox().inflate(.5);
                if(!box.contains(pos)&&box.clip(pos,next).isEmpty())continue;
                contact=true;
                float damage=(float)Math.clamp(velocity.length()*8.5,1,10);
                if(e.hurtServer(level,LbcGaycaster.damage(owner,DamageTypes.FALLING_BLOCK),damage)&&e instanceof ServerPlayer&&e!=owner)
                    host.game.items().mana().award(owner,"lbc:true_advancements/event/new_year/snowferz");
            }
            spin++;pos=next;display.setPos(pos);rotate();
            return contact;
        }
        boolean tick(){
            if(display.isRemoved()||flight>200)return false;
            if(host.game.items().timeStop().stopped(level))return true;
            flight++;
            var next=pos.add(velocity);
            if(!LbcSnowferz.resident(level,BlockPos.containing(next)))return false;
            var hit=level.clip(new ClipContext(pos,next,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,display));
            boolean wall=hit.getType()==HitResult.Type.BLOCK;
            boolean body=advance(wall?hit.getLocation():next);
            velocity=velocity.add(0,-GRAVITY,0);
            if(!wall&&!body)return true;
            var landing=wall?hit.getBlockPos().relative(hit.getDirection()):BlockPos.containing(pos);
            for(int i=0;i<4;i++,landing=landing.above()){
                if(!LbcSnowferz.resident(level,landing))break;
                if(!level.getBlockState(landing).canBeReplaced())continue;
                host.game.maps().restoreSnapshot(level,landing,snapshot,MOVE_FLAGS);
                level.playSound(null,landing,snapshot.state().getSoundType().getPlaceSound(),SoundSource.BLOCKS,1,.8f);
                break;
            }
            return false;
        }
    }
}
