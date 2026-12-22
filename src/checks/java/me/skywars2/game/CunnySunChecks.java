package me.skywars2.game;

import eu.pb4.polymer.virtualentity.api.data.DisplayEntityData;
import java.util.ArrayList;
import java.util.List;
import me.skywars2.SkyWars2;
import me.skywars2.game.effects.ItemEffectLevels;
import me.skywars2.game.match.checkpoints.MatchPlayerCheckpoint;
import me.skywars2.game.world.terrain.LbcCunny;
import me.skywars2.game.world.terrain.LbcCunnyItems;
import me.skywars2.game.world.terrain.LbcCunnySun;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Real native item activation, environmental hurt cooldown, shared distant initialization and creator death. */
public final class CunnySunChecks {
    private static Scene running;private static boolean listening;private static int hits;private static boolean wild=true;
    private CunnySunChecks(){}
    public static void run(GameController game){
        require(running==null,"exclusive fixture");
        if(!listening){listening=true;ServerLivingEntityEvents.AFTER_DAMAGE.register((victim,source,base,taken,blocked)->{
            if(running!=null&&victim==running.base.other&&!blocked){hits++;wild&=source.getEntity()==null&&source.getDirectEntity()==null&&source.is(DamageTypes.IN_FIRE);}
        });}
        var scene=new Scene(game);running=scene;
        try{scene.start();}catch(Throwable error){running=null;scene.close();throw error;}
    }
    public static void tick(GameController game){
        var scene=running;if(scene==null)return;
        try{if(!scene.step())return;running=null;scene.close();SkyWars2.LOGGER.info("[check] PASS cunny-sun (native XVIII, ownerless radial lava/fire, HurtTime, shared unlimited-range display, ordered distant initialization, no idle packet spam, creator death and typed replay)");}
        catch(Throwable error){running=null;scene.close();SkyWars2.LOGGER.error("[check] FAIL cunny-sun",error);}
    }
    private static final class Scene implements AutoCloseable{
        final GameController game;final WoolBucketChecks.Fixture base;final LbcCunny service;final LbcCunny.State original;
        final MatchPlayerCheckpoint ownerSnapshot,otherSnapshot;final List<Entity> owned=new ArrayList<>();
        Cow cow;ItemEntity stick,netherite;LbcCunnySun.Image image;int started,stage,when,warmupPing;boolean closed;
        Scene(GameController game){this.game=game;base=new WoolBucketChecks.Fixture(game,false);service=game.items().cunny();original=service.state();ownerSnapshot=new MatchPlayerCheckpoint(game,base.owner);otherSnapshot=new MatchPlayerCheckpoint(game,base.other);}
        void start(){
            base.prepareParticipants();base.owner.addEffect(ItemEffectLevels.create(MobEffects.FIRE_RESISTANCE,2000,0));
            base.move(base.other,base.home.add(125,0,0));hits=0;wild=true;
            cow=new Cow(EntityTypes.COW,base.level);cow.setNoAi(true);cow.setNoGravity(true);cow.setPos(base.home.add(10,0,0));publish(cow);
            stick=new ItemEntity(base.level,base.home.x+12,base.home.y,base.home.z,new ItemStack(Items.STICK));stick.setNoGravity(true);publish(stick);
            netherite=new ItemEntity(base.level,base.home.x+14,base.home.y,base.home.z,new ItemStack(Items.NETHERITE_INGOT));netherite.setNoGravity(true);publish(netherite);
            var stack=new ItemStack(LbcCunnyItems.SLABS.get(18),2);base.owner.setItemInHand(InteractionHand.MAIN_HAND,stack);
            long castStart=System.nanoTime();
            require(base.owner.gameMode.useItem(base.owner,base.level,stack,InteractionHand.MAIN_HAND).consumesAction()&&stack.getCount()==1,"actual native XVIII spends one held slab");
            SkyWars2.LOGGER.info("[check] Sun cold native cast={}us",(System.nanoTime()-castStart)/1000);
            if(Boolean.getBoolean("skywars2.check.sunSpawnPerformance")){
                long first=System.nanoTime();service.suns().tickDamage();
                SkyWars2.LOGGER.info("[check] Sun cold first damage={}us cast-to-result={}us",(System.nanoTime()-first)/1000,(System.nanoTime()-castStart)/1000);
            }
            require(service.suns().count()==1,"one sun created");image=service.suns().state().getFirst();
            require(image.center().equals(base.owner.position())&&image.level().equals(base.level.dimension()),"sun centered exactly on its caster");
            require(service.suns().viewerCount()==2&&service.suns().display(base.owner,image.id())!=null&&service.suns().display(base.owner,image.id())==service.suns().display(base.other,image.id()),"both actual clients watch one shared display at the real sun center");
            verifyInitialWatch();
            started=when=game.server().getTickCount();
        }
        List<Packet<?>> packets(){var out=new ArrayList<Packet<?>>();for(var packet:base.audience.packets())flatten(packet,out);return out;}
        int lastPing(){return packets().stream().filter(p->p instanceof ClientboundPingPacket).map(p->((ClientboundPingPacket)p).getId()).reduce((a,b)->b).orElseThrow();}
        void endTick(){base.other.connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);}
        void acknowledge(int id){service.suns().initialization().pong(base.other.connection,id);}
        void ready(){
            require(service.suns().initialization().pendingCount()==0,"one shared display revealed after two ordered client end-ticks");
            int id=service.suns().display(base.other,image.id()).getEntityId();
            var moves=packets().stream().filter(p->p instanceof ClientboundEntityPositionSyncPacket move&&move.id()==id).map(p->(ClientboundEntityPositionSyncPacket)p).toList();
            require(!moves.isEmpty()&&moves.getLast().position().endPosition().equals(image.center()),"same display ID placed at the actual sun center after initialization");
            var data=packets().stream().filter(p->p instanceof ClientboundSetEntityDataPacket update&&update.id()==id).map(p->(ClientboundSetEntityDataPacket)p).toList();
            require(data.getLast().packedItems().stream().anyMatch(v->v.id()==DisplayEntityData.VIEW_RANGE.id()&&v.value().equals(Float.MAX_VALUE)),"reveal restores infinite native view_range");
        }
        void verifyInitialWatch(){
            var init=service.suns().initialization();int id=service.suns().display(base.other,image.id()).getEntityId();
            require(init.pendingCount()==1,"only the far recipient needs initialization");
            var spawn=packets().stream().filter(p->p instanceof ClientboundAddEntityPacket add&&add.getId()==id).map(p->(ClientboundAddEntityPacket)p).findFirst().orElseThrow();
            require(new net.minecraft.world.phys.Vec3(spawn.getX(),spawn.getY(),spawn.getZ()).equals(base.other.getCamera().getEyePosition()),"distant recipient initializes the SAME entity inside its loaded camera chunk");
            require(packets().stream().anyMatch(p->p instanceof ClientboundSetEntityDataPacket data&&data.id()==id&&data.packedItems().stream().anyMatch(v->v.id()==DisplayEntityData.VIEW_RANGE.id()&&v.value().equals(0.0F))),"per-recipient view_range zero suppresses even an eye-centered warmup without a white flash");
            require(service.suns().display(base.owner,image.id()).getViewRange()==Float.MAX_VALUE,"recipient warmup never changes shared metadata");
            int ping=lastPing();endTick();endTick();acknowledge(ping+1);endTick();
            require(init.pendingCount()==1,"end-ticks before the matching Pong and unrelated Pongs never reveal");
            acknowledge(ping);endTick();require(init.pendingCount()==1,"first ordered end-tick cannot reveal prematurely");endTick();ready();
            int before=base.audience.packets().size();acknowledge(ping);endTick();endTick();
            require(base.audience.packets().size()==before,"late duplicate Pong/end-ticks cannot replay reveal packets");
        }
        void publish(Entity entity){require(base.level.addFreshEntity(entity),"native fixture actor published");owned.add(entity);}
        boolean step(){
            int now=game.server().getTickCount();require(now-started<160,"bounded native sun scene");
            if(stage==0){
                if(hits==0)return false;
                require(base.owner.isAlive()&&base.owner.getHealth()==1000,"native fire resistance protects inside lava sun");
                require(base.other.getHealth()==995&&hits==1&&wild,"five native fire damage outside, source has no caster");
                require(!cow.isAlive()&&stick.isRemoved()&&!netherite.isRemoved(),"core lava affects mobs and loose items, preserving native fire resistance");
                long before=System.nanoTime();for(int i=0;i<20;i++)service.suns().tickDamage();long elapsed=System.nanoTime()-before;
                require(base.other.getHealth()==995&&hits==1,"repeated tick attempts respect existing HurtTime");
                SkyWars2.LOGGER.info("[check] Sun native damage benchmark: 20 spatial passes={}us, attempts={}",elapsed/1000,service.suns().attempts());
                when=now;stage=1;return false;
            }
            if(stage==1){
                if(now-when<11)return false;
                require(base.other.getHealth()<995&&hits>=2&&wild,"ordinary hurt cooldown eventually permits the next fire hit");
                base.move(base.other,base.home.add(175,0,0));base.other.setHealth(1000);base.other.setInvulnerableTime(0);base.other.damageCooldownTime=0;
                hits=0;when=now;stage=2;return false;
            }
            if(stage==2){
                if(hits==0)return false;
                require(base.other.getHealth()==998&&wild,"two native fire damage fifty through one hundred blocks outside surface");
                base.move(base.other,base.home.add(201,0,0));base.other.setHealth(1000);base.other.setInvulnerableTime(0);hits=0;when=now;stage=3;return false;
            }
            if(stage==3){
                if(now-when<3)return false;
                require(base.other.getHealth()==1000&&hits==0,"outside outer heat radius remains untouched");
                if(Boolean.getBoolean("skywars2.check.sunSpawnPerformance"))CunnySunSpawnPerformanceChecks.run(game,base,service);
                base.move(base.other,base.home.add(500_000,0,0));service.suns().tickPresentation();
                var display=service.suns().display(base.other,image.id());
                require(display!=null&&display==service.suns().display(base.owner,image.id()),"distant real client still watches the same source-world display");
                require(display.getViewRange()==Float.MAX_VALUE,"unlimited view_range survives actual virtual display metadata");
                var nativeDisplay=new net.minecraft.world.entity.Display.ItemDisplay(EntityTypes.ITEM_DISPLAY,base.level);
                nativeDisplay.setViewRange(display.getViewRange());nativeDisplay.setWidth(0);nativeDisplay.setHeight(0);
                require(nativeDisplay.shouldRenderAtSqrDistance(120_000_000.0*120_000_000.0),"native client distance predicate admits the entire world's diagonal");
                int packets=base.audience.packets().size();for(int i=0;i<20;i++)service.suns().tickPresentation();
                require(base.audience.packets().size()==packets,"stationary or turning viewers require no per-frame server particle/metadata packets");
                var saved=service.state();service.suns().stop();require(service.suns().count()==0,"owned visuals retire cleanly");
                service.restore(saved);require(service.suns().count()==1&&service.suns().state().getFirst().equals(image),"typed rollback preserves sun position, identity and dimension");
                var init=service.suns().initialization();int oldPing=lastPing();
                require(init.pendingCount()==1,"restored distant watcher initializes anew");
                base.move(base.other,base.home.add(500_032,0,0));service.suns().tickPresentation();
                int movedPing=lastPing();require(movedPing!=oldPing,"moving beyond warmup chunk restarts the ordered barrier");
                acknowledge(oldPing);endTick();endTick();require(init.pendingCount()==1,"old camera barrier cannot reveal the relocated warmup");
                var ticks=game.server().tickRateManager();ticks.setFrozen(true);service.suns().tickPresentation();
                acknowledge(movedPing);endTick();endTick();require(init.pendingCount()==1,"frozen client end-ticks never initialize a display");
                ticks.setFrozen(false);service.suns().tickPresentation();warmupPing=lastPing();
                require(warmupPing!=movedPing,"unfreeze requires a fresh ordered barrier");
                acknowledge(movedPing);endTick();endTick();require(init.pendingCount()==1,"pre-unfreeze acknowledgement remains stale");
                base.other.connection.handlePong(new ServerboundPongPacket(warmupPing));
                when=now;stage=4;return false;
            }
            if(stage==4){
                if(now==when)return false;
                require(service.suns().initialization().pendingCount()==1,"native Pong handler alone does not reveal");
                endTick();require(service.suns().initialization().pendingCount()==1,"native Pong still requires two subsequent client end-ticks");endTick();ready();
                base.owner.removeEffect(MobEffects.FIRE_RESISTANCE);base.owner.setInvulnerableTime(0);base.owner.damageCooldownTime=0;
                stage=5;return false;
            }
            if(base.owner.isAlive())return false;
            require(service.suns().count()==1,"sun survives its creator's native death");
            return true;
        }
        public void close(){
            if(closed)return;closed=true;boolean ownerDied=base.owner.isDeadOrDying(),otherDied=base.other.isDeadOrDying();
            service.suns().stop();for(var entity:owned)entity.discard();
            try{base.close();}finally{
                boolean frozen=game.server().tickRateManager().isFrozen();game.server().tickRateManager().setFrozen(true);
                try{if(ownerDied)base.owner.setHealth(0);ownerSnapshot.restoreFrozen();if(otherDied)base.other.setHealth(0);otherSnapshot.restoreFrozen();service.restore(original);}
                finally{game.server().tickRateManager().setFrozen(frozen);}
            }
        }
    }
    private static void flatten(Packet<?> packet,List<Packet<?>> out){
        if(packet instanceof ClientboundBundlePacket bundle){for(var nested:bundle.subPackets())flatten(nested,out);}else out.add(packet);
    }
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("Cunny sun: "+why);}
}
