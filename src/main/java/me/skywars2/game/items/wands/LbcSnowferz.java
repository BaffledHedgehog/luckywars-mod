package me.skywars2.game.items.wands;

import java.util.*;
import me.skywars2.game.GameController;
import me.skywars2.game.academy.LbcAcademy;
import me.skywars2.game.effects.magic.LbcOverload;
import me.skywars2.game.items.gadgets.LbcModeScroll;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.ScoreHolder;

/** One lifetime owner for Snowferz casts, detached physical debris and its Academy trial. */
public final class LbcSnowferz {
    static final ScoreHolder MANA_COST=ScoreHolder.forNameOnly("snowferz_mana_use");
    private static final String[] MODES={"new_year.snowferz.mode.1","new_year.snowferz.mode.2","new_year.snowferz.mode.3"};
    private static final String HELPER="skywars2.snowferz";
    private static final Identifier WIND=Identifier.parse("minecraft:item.elytra.flying");
    private static final Holder<SoundEvent> SOUND=Holder.direct(SoundEvent.createVariableRangeEvent(WIND));
    final GameController game;
    final SnowferzStream stream;
    private final List<SnowferzTornado> storms=new ArrayList<>();
    final List<SnowferzTornado.Debris> debris=new ArrayList<>();
    private final Map<ServerPlayer,SnowferzTrial> trials=new HashMap<>();
    private final Map<ServerPlayer,Vec3> listeners=new HashMap<>();
    private final Set<Display> helpers=Collections.newSetFromMap(new IdentityHashMap<>());
    private int clock;

    public LbcSnowferz(GameController game){this.game=game;stream=new SnowferzStream(this);}
    public int blizzardTicks(ServerPlayer p){return stream.remaining.getOrDefault(p,0);}
    public int activeStorms(){return storms.size();}
    public int debrisCount(){return debris.size();}
    public boolean meditating(ServerPlayer p){return trials.containsKey(p);}
    public int displays(){return helpers.size();}

    boolean spawn(Display display,Vec3 pos) {
        display.setPos(pos);display.setNoGravity(true);display.setPosRotInterpolationDuration(1);
        display.setTransformationInterpolationDuration(1);
        display.entityTags().add(HELPER);game.items().markCurrentItemEpoch(display);
        helpers.add(display);
        if(((ServerLevel)display.level()).addFreshEntity(display)&&!display.isRemoved())return true;
        discard(display);return false;
    }
    void discard(Display display){helpers.remove(display);display.discard();}
    public void loaded(Entity e){
        if(e instanceof Display d&&d.entityTags().contains(HELPER)&&!helpers.contains(d))d.discard();
    }

    boolean active(ServerPlayer p,ServerLevel level) {
        return game.playing()&&p.level()==level&&!p.isRemoved()&&p.isAlive()&&game.canUseGameplayItems(p)&&!game.isObserver(p);
    }
    static boolean resident(ServerLevel level,BlockPos pos){
        return pos.getY()>=level.getMinY()&&pos.getY()<level.getMaxY()&&level.hasChunkAt(pos);
    }
    private Vec3 aimed(ServerPlayer owner) {
        var level=owner.level();var from=owner.getEyePosition();var step=owner.getLookAngle();
        for(int i=0;i<96;i++){
            var to=from.add(step);
            if(!resident(level,BlockPos.containing(to)))return null;
            var hit=level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,owner));
            if(hit.getType()==HitResult.Type.BLOCK)return hit.getLocation().add(0,.01,0);
            from=to;
        }
        return null;
    }
    public boolean use(ServerPlayer owner,InteractionHand hand,ItemStack stack){
        var items=game.items();var mana=items.mana();var level=owner.level();
        if(!active(owner,level)||!mana.visible(owner)||items.actionsBlocked(owner)||items.wands().inputTimeStopped(owner)
                ||items.magic().suppressed(owner)||items.magic().suppressedAt(level,owner.getEyePosition()))return false;
        int cost=mana.score(MANA_COST,"lbc.math").get();
        var data=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        boolean upgraded=stack.is(LbcWands.ACADEMY_SNOWFERZ)||data.getIntOr("upgraded",0)==1;
        int mode=upgraded?Math.clamp(data.getIntOr("mode",1),1,3):1;
        if(owner.isShiftKeyDown()){
            if(upgraded){
                int next=LbcModeScroll.next(mode,3);data.putInt("mode",next);
                stack.set(DataComponents.CUSTOM_DATA,CustomData.of(data));owner.getInventory().setChanged();
                owner.sendSystemMessage(Component.translatable(MODES[next-1]).withStyle(ChatFormatting.AQUA));return true;
            }
            if(LbcAcademy.trial(stack)){
                if(trials.containsKey(owner))return false;
                var trial=new SnowferzTrial(this,owner,hand,stack);
                if(!trial.begin(cost))return false;
                trials.put(owner,trial);return true;
            }
        }
        if(mode==3){
            if(!mana.trySpendWand(owner,cost))return false;
            stream.remaining.merge(owner,6*20,Integer::sum);
            mana.award(owner,"lbc:true_advancements/potions/effect_blizzard");
        }else{
            double a=mode==2?owner.getRandom().nextDouble()*Math.PI*2:Math.toRadians(owner.getYRot());
            var direction=new Vec3(-Math.sin(a),0,Math.cos(a));
            Vec3 at=mode==2?aimed(owner):owner.position().add(direction.scale(4));
            if(at==null||!resident(level,BlockPos.containing(at))||items.magic().suppressedAt(level,at))return false;
            int before=mana.get(owner);
            if(!mana.trySpendWand(owner,cost))return false;
            var storm=new SnowferzTornado(this,owner,at,direction.scale(mode==2?.01:.1));
            if(!storm.begin()){mana.set(owner,before);return false;}
            storms.add(storm);
        }
        LbcOverload.sound(owner,owner.position(),"minecraft:lbcsounds.snow_wand",2,.8f,0);
        items.wands().wandCasted(owner);return true;
    }

    // One positional wind per listener. Removing one of several storms must not
    // mute another one or stop a player's ordinary Elytra sounds.
    private void updateWind(){
        if(storms.isEmpty()&&stream.remaining.isEmpty()&&listeners.isEmpty())return;
        for(var player:game.server().getPlayerList().getPlayers()){
            Vec3 source=stream.remaining.containsKey(player)?player.position():null;
            double near=source==null?24*24:0;
            for(var storm:storms)if(player.level()==storm.level){
                double d=player.position().distanceToSqr(storm.at);
                if(d<near){near=d;source=storm.at;}
            }
            for(var owner:stream.remaining.keySet())if(owner.level()==player.level()){
                double d=player.position().distanceToSqr(owner.position());
                if(d<near){near=d;source=owner.position();}
            }
            var prev=listeners.get(player);
            if(source==null){stopWind(player);continue;}
            if(prev!=null&&clock%60!=0&&source.distanceToSqr(prev)<16)continue;
            stopWind(player);listeners.put(player,source);
            player.connection.send(new ClientboundSoundPacket(SOUND,SoundSource.WEATHER,source.x,source.y,source.z,1.5f,1,0));
        }
    }
    private void stopWind(ServerPlayer player){
        if(listeners.remove(player)!=null)player.connection.send(new ClientboundStopSoundPacket(WIND,SoundSource.WEATHER));
    }
    public void tick(){
        clock++;
        for(var t:List.copyOf(trials.values()))if(!t.tick()){t.close();trials.remove(t.owner,t);}
        for(var s:List.copyOf(storms))if(!s.tick()){s.end(true);storms.remove(s);}
        for(var b:List.copyOf(debris))if(!b.tick()){discard(b.display);debris.remove(b);}
        stream.tick();updateWind();
    }
    public boolean dryMelt(ServerLevel level,BlockPos pos){return stream.dryMelt(level,pos);}
    public void replaced(ServerLevel level,BlockPos pos){stream.replaced(level,pos);}
    public void forget(ServerPlayer p){
        var trial=trials.remove(p);if(trial!=null)trial.close();
        stream.remaining.remove(p);stopWind(p);
        for(var s:List.copyOf(storms))if(s.owner==p){s.end(true);storms.remove(s);}
    }
    public void stop(){
        for(var p:List.copyOf(listeners.keySet()))stopWind(p);
        for(var t:trials.values())t.close();
        trials.clear();stream.stop();storms.clear();debris.clear();
        for(var d:List.copyOf(helpers))discard(d);
    }
}
