package me.skywars2.game.items.wands;

import java.util.ArrayList;
import java.util.List;
import me.skywars2.game.academy.LbcAcademy;
import me.skywars2.game.effects.magic.LbcOverload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

/** Trial progress belongs to the exact hand stack the Academy marked. */
final class SnowferzTrial {
    private static final int SPAWN_Y=20;
    private static final int STRIPES_START=40, AIM_START=160, WALL_START=240;
    private static final int WALL_INTERVAL=34, LAST_WAVE=WALL_START+4*WALL_INTERVAL;
    private static final int REPLACE=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS;
    private static final int SILENT=REPLACE|Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;
    final LbcSnowferz host;
    final ServerPlayer owner;
    private final ServerLevel level;
    private final InteractionHand hand;
    private final ItemStack stack;
    private final BlockPos origin;
    private final List<Flake> falling=new ArrayList<>();
    private Vec3 prev,velocity=Vec3.ZERO;
    private int age;

    SnowferzTrial(LbcSnowferz host,ServerPlayer owner,InteractionHand hand,ItemStack stack){
        this.host=host;this.owner=owner;level=owner.level();this.hand=hand;this.stack=stack;
        // Fit both the floor and the full fall into the dimension. Shortening
        // the fall at the ceiling would remove the warning time for each wave.
        var feet=owner.blockPosition();
        origin=feet.atY(Math.clamp(feet.getY(),level.getMinY()+1,level.getMaxY()-1-SPAWN_Y));
        prev=owner.position();
    }
    boolean begin(int cost){
        for(int x:new int[]{-6,6})for(int z:new int[]{-6,6})
            if(!LbcSnowferz.resident(level,origin.offset(x,-1,z))||!LbcSnowferz.resident(level,origin.offset(x,SPAWN_Y,z)))return false;
        // Charge once after admission and before changing any blocks, including the normal Overload overdraft.
        if(!host.game.items().mana().trySpendWand(owner,cost))return false;
        boolean drops=level.getGameRules().get(GameRules.BLOCK_DROPS);
        for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++){
            boolean wall=Math.abs(x)==6||Math.abs(z)==6;
            for(int y=wall?4:SPAWN_Y;y>=(wall?0:-1);y--){
                var p=origin.offset(x,y,z);
                var state=level.getBlockState(p);
                var target=y<0||wall?Blocks.SNOW_BLOCK.defaultBlockState():Blocks.AIR.defaultBlockState();
                if(state==target||state.isAir()&&target.isAir()||state.getDestroySpeed(level,p)<0)continue;
                replace(p,state,target,drops);
            }
        }
        if(owner.blockPosition().getY()!=origin.getY()){
            // Protected blocks survive construction. Prefer the original column,
            // then the nearest clear cell rather than putting the caster in bedrock.
            Vec3 landing=owner.position();
            search: for(int y=0;y<5;y++)for(int radius=0;radius<=5;radius++)for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                if(Math.max(Math.abs(x),Math.abs(z))!=radius)continue;
                var at=Vec3.atBottomCenterOf(origin.offset(x,y,z));
                if(level.noCollision(owner,owner.getBoundingBox().move(at.subtract(owner.position())))){
                    landing=at;break search;
                }
            }
            owner.teleportTo(landing.x,landing.y,landing.z);
            owner.setDeltaMovement(Vec3.ZERO);owner.fallDistance=0;prev=owner.position();
        }
        LbcOverload.sound(owner,owner.position(),"minecraft:lbcsounds.snow_wand",2,.8f,0);
        owner.sendSystemMessage(Component.translatable("new_year.snowferz.trial").withStyle(ChatFormatting.AQUA));
        return true;
    }
    private void replace(BlockPos p,BlockState state,BlockState target,boolean drops){
        // Roll in the same no-tool context as destroyBlock. Reusing the result
        // keeps a conditional loot roll and its break feedback in sync.
        if(drops&&!state.isAir()&&!state.is(BlockTags.SNOW)&&!state.is(BlockTags.ICE)){
            var loot=Block.getDrops(state,level,p,state.hasBlockEntity()?level.getBlockEntity(p):null);
            if(loot.stream().anyMatch(stack->!stack.isEmpty())){
                if(level.setBlock(p,target,REPLACE)){
                    state.getBlock().spawnDestroyParticles(level,p,state);
                    for(var item:loot)Block.popResource(level,p,item);
                    state.spawnAfterBreak(level,p,ItemStack.EMPTY,true);
                    level.gameEvent(GameEvent.BLOCK_DESTROY,p,GameEvent.Context.of(state));
                }
                return;
            }
        }
        level.setBlock(p,target,SILENT);
    }
    private void snow(int x,int z){
        var pos=origin.offset(x,SPAWN_Y,z);
        if(!level.getBlockState(pos).isAir())return;
        var display=new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY,level);
        display.setBlockState(Blocks.POWDER_SNOW.defaultBlockState());
        if(host.spawn(display,new Vec3(pos.getX(),pos.getY(),pos.getZ())))falling.add(new Flake(display));
    }
    private void pattern(Vec3 now,Vec3 current){
        var random=owner.getRandom();
        if(age<STRIPES_START){
            if(age%2!=0)return;
            int x=random.nextInt(9)-4,z=random.nextInt(9)-4;
            snow(x,z);
            for(int d=-1;d<=1;d+=2){
                if(age%4==0){snow(x+d,z);snow(x,z+d);}
                else{snow(x+d,z+d);snow(x+d,z-d);}
            }
        }else if(age<AIM_START){
            if((age-STRIPES_START)%10==0){
                int offset=random.nextInt(3);boolean horizontal=random.nextBoolean();
                for(int stripe=-5+offset;stripe<=5;stripe+=3)for(int j=-5;j<=5;j++)
                    snow(horizontal?stripe:j,horizontal?j:stripe);
            }
        }else if(age<WALL_START){
            // Infer motion from successive server positions (player deltaMovement is usually zero).
            // Project the whole fall; damp the acceleration to avoid extrapolating one input jerk.
            var prediction=now.add(current.scale(35)).add(current.subtract(velocity).scale(12));
            var pos=BlockPos.containing(prediction).subtract(origin);
            snow(Math.clamp(pos.getX(),-5,5),Math.clamp(pos.getZ(),-5,5));
        }else if(age<=LAST_WAVE&&(age-WALL_START)%WALL_INTERVAL==0){
            int gapX=random.nextInt(10)-5,gapZ=random.nextInt(10)-5;
            for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++)
                if(x<gapX||x>gapX+1||z<gapZ||z>gapZ+1)snow(x,z);
        }
    }

    boolean tick(){
        if(!host.active(owner,level))return false;
        if(owner.getItemInHand(hand)!=stack||!LbcAcademy.trial(stack))return fail("gaycaster_meditate_no_wand");
        if(host.game.items().timeStop().stopped(level))return true;
        var delta=owner.blockPosition().subtract(origin);
        if(Math.abs(delta.getX())>5||Math.abs(delta.getZ())>5||delta.getY()<0||delta.getY()>=5)
            return fail("new_year.snowferz.left");
        // The aimed phase needs every velocity sample, even between striped waves.
        var now=owner.position();
        var current=now.subtract(prev);
        pattern(now,current);
        prev=now;velocity=current;age++;
        for(int i=falling.size()-1;i>=0;i--){
            var flake=falling.get(i);
            if(flake.actor.isRemoved())return fail("new_year.snowferz.failed");
            if(flake.advance()){
                host.discard(flake.actor);falling.remove(i);
                if(flake.hit){
                    fail("new_year.snowferz.failed");
                    var damage=new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DamageTypes.FALLING_BLOCK));
                    owner.hurtServer(level,damage,4);
                    return false;
                }
            }
        }
        if(age>LAST_WAVE&&falling.isEmpty()){
            host.game.items().academy().ready(owner,hand,stack);
            return false;
        }
        return true;
    }
    private boolean fail(String key){
        owner.sendSystemMessage(Component.translatable(key).withStyle(ChatFormatting.RED));return false;
    }
    void close(){
        for(var flake:falling)host.discard(flake.actor);
        falling.clear();
    }
    private final class Flake {
        private static final double INSET=.1;
        final Display.BlockDisplay actor;
        double speed,previousY;
        BlockPos landing;
        boolean hit;
        Flake(Display.BlockDisplay actor){this.actor=actor;previousY=actor.getY();}
        boolean advance(){
            double x=actor.getX(),z=actor.getZ(),top=actor.getY();
            // LbcSnowferz.spawn interpolates each move for one tick. Test the
            // last segment against the player's current position, including
            // the final descent before replacing the display with terrain.
            if(top<=previousY&&owner.getBoundingBox().intersects(
                    x+INSET,top+INSET,z+INSET,x+1-INSET,previousY+1-INSET,z+1-INSET)){
                hit=true;return true;
            }
            if(landing!=null){
                var state=level.getBlockState(landing);
                if(state.is(Blocks.POWDER_SNOW)||!state.getCollisionShape(level,landing).isEmpty())return settle(landing);
                landing=null; // Support disappeared during the last interpolation.
            }
            previousY=top;
            double next=top-(speed+.04);
            speed=(speed+.04)*.98;
            if(next<origin.getY()-2)return true;
            for(int y=(int)Math.floor(top);y>=(int)Math.floor(next);y--){
                var pos=new BlockPos((int)x,y,(int)z);
                var state=level.getBlockState(pos);
                if(state.is(Blocks.POWDER_SNOW)||!state.getCollisionShape(level,pos).isEmpty()){
                    if(y+1>top)return settle(pos);
                    landing=pos;next=y+1;break;
                }
            }
            actor.setPos(x,next,z);return false;
        }
        private boolean settle(BlockPos surface){
            if(level.getBlockState(surface).is(Blocks.POWDER_SNOW))level.setBlock(surface,Blocks.AIR.defaultBlockState(),SILENT);
            else if(level.getBlockState(surface.above()).canBeReplaced())
                level.setBlock(surface.above(),Blocks.POWDER_SNOW.defaultBlockState(),Block.UPDATE_CLIENTS);
            return true;
        }
    }
}
