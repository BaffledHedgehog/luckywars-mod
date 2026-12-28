package me.skywars2.game.items.gadgets;

import eu.pb4.polymer.core.api.item.SimplePolymerItem;
import java.util.*;
import me.skywars2.game.GameController;
import me.skywars2.game.entities.LbcDimensionItems;
import me.skywars2.game.entities.mobs.summons.LbcSpecialEggs;
import me.skywars2.game.entities.mobs.summons.LbcSpecialEggs.Kind;
import me.skywars2.game.items.drops.LbcChaosTraps.SantaTrap;
import me.skywars2.game.items.drops.LbcSpecialDrops;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import me.skywars2.game.effects.magic.LbcOverload;
import me.skywars2.game.effects.ItemEffectLevels;
import me.skywars2.game.items.ItemData;
import me.skywars2.game.items.LbcUtilityItemPrototypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.stats.Stats;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** Resident-only sleigh flights. Each admission owns its finite family and falling gifts. */
public final class LbcSantaContract {
    public static final String TAG="skywars2.santa_contract";
    public static final Item TOKEN=Registry.register(BuiltInRegistries.ITEM,Identifier.parse("skywars2:santa_contract"),new Contract(
            LbcUtilityItemPrototypes.deferredProperties("skywars2:santa_contract","/data/lbc/loot_table/new_year/santa_contract.json",Items.PAPER,64)));
    public static final int DURATION=300;
    private final GameController game;
    private final List<Flight> flights=new ArrayList<>();
    private int lastTick=Integer.MIN_VALUE;
    // Lazy so loading the contract's registry item never registers spawn eggs.
    static final class Gifts {
        static final List<Kind> MOBS=List.of(Kind.SLAB,Kind.LOW_VEX,Kind.SARVATRA_CREEPER,
                Kind.FAT_SKELETON,Kind.LUCKY_PIG,Kind.HONEY_BEE,Kind.ANT);
        static final List<SantaTrap> TRAPS=List.of(SantaTrap.values());
    }
    private static final class Gift {
        final Display.ItemDisplay body; int age;
        Gift(Display.ItemDisplay body){this.body=body;}
    }
    static final class Flight {
        // Retain admission context for this bounded flight: an accepted consumable outlives logout/death.
        final ServerPlayer author; final ServerLevel level; final String epoch; final Vec3 start,direction;
        final List<Entity> family=new ArrayList<>(); final List<Gift> gifts=new ArrayList<>(); int age; boolean ended;
        Flight(ServerPlayer p,String epoch,Vec3 start,Vec3 direction){author=p;level=p.level();this.epoch=epoch;this.start=start;this.direction=direction;}
    }
    public LbcSantaContract(GameController game){this.game=game;}
    public static void register(){}
    public static boolean matches(ItemStack stack){return !stack.isEmpty()&&ItemData.intValue(stack,"santa_contract",0)==1;}
    private boolean admitted(ServerPlayer p){return game.playing()&&game.stage()!=GameController.Stage.ENDING&&!game.maps().busy()
            &&p.isAlive()&&!p.isRemoved()&&!p.isSpectator()&&!game.isObserver(p)&&game.canUseGameplayItems(p)
            &&LbcDimensionItems.ordinary(p)&&game.items().wands().validRoleTarget(p,false)&&!game.items().actionsBlocked(p)
            &&!game.items().wands().inputTimeStopped(p)&&!game.items().timeStop().stopped(p.level())&&game.server().tickRateManager().runsNormally();}
    public static Vec3 localRight(float yaw){double radians=Math.toRadians(yaw);return new Vec3(-Math.cos(radians),0,-Math.sin(radians));}
    public static Vec3 position(Vec3 start,Vec3 direction,int age){return start.add(direction.scale(80.0*Math.min(DURATION,age)/DURATION));}
    /** Quadratic downward motion starts gently and accelerates without an unbounded physics body. */
    public static double giftStep(int age){return .035+.012*age;}
    private static boolean resident(ServerLevel level,Vec3 at){return at.y>=level.getMinY()&&at.y<level.getMaxY()
            &&level.getChunkSource().getChunkNow(BlockPos.containing(at).getX()>>4,BlockPos.containing(at).getZ()>>4)!=null;}
    private Vec3 target(ServerPlayer p){
        var level=p.level();var from=p.getEyePosition();var direction=p.getLookAngle();
        // Bound each collision query to a known resident half-block segment; native long rays can load chunks.
        for(int i=1;i<=256;i++){
            var to=from.add(direction.scale(.5));if(!resident(level,to))return null;
            var hit=level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
            if(hit.getType()==HitResult.Type.BLOCK)return hit.getLocation();
            var bodies=level.getEntitiesOfClass(LivingEntity.class,new AABB(from,to).inflate(.15),
                    e->e!=p&&e.isAlive()&&game.items().wands().projectileTarget(p,e));
            if(!bodies.isEmpty())return bodies.getFirst().position();from=to;
        }
        return null;
    }
    public boolean use(ServerPlayer p,InteractionHand hand){
        var stack=p.getItemInHand(hand);if(!matches(stack)||!admitted(p)||game.items().magic().suppressed(p))return false;
        var target=target(p);if(target==null)return false;
        if(Double.isFinite(game.items().magic().suppressionFraction(p.level(),p.getEyePosition(),target)))return false;
        // Source ^40 ^40 ^ is local left at the looked-at position, using the caster's flat yaw.
        var start=target.add(localRight(p.getYRot()).scale(-40)).add(0,40,0);
        var direction=target.add(0,40,0).subtract(start).normalize();if(direction.lengthSqr()<.9)return false;
        var flight=new Flight(p,game.items().epoch(),start,direction);
        if(!spawnFamily(flight)){cleanup(flight,false);return false;}
        flights.add(flight);p.awardStat(Stats.ITEM_USED.get(stack.getItem()));stack.consume(1,p);p.getInventory().setChanged();
        game.items().mana().award(p,"lbc:true_advancements/event/new_year/santa_contract");
        LbcOverload.sound(p.level(),target,"minecraft:lbcsounds.santa_contract",1000,1,0,0);
        return true;
    }
    private boolean insert(Flight f,Entity body,Vec3 at){
        if(body==null||!resident(f.level,at)||game.items().magic().suppressedAt(f.level,at))return false;
        body.setPos(at);body.setNoGravity(true);body.entityTags().add(TAG);game.items().markCurrentItemEpoch(body);
        if(body instanceof Mob mob){mob.setNoAi(true);mob.setPersistenceRequired();}
        if(!f.level.addFreshEntity(body)){body.discard();return false;}f.family.add(body);return true;
    }
    private Vec3 donkeyOffset(Flight f,int index){var right=new Vec3(-f.direction.z,0,f.direction.x).normalize();
        return f.direction.scale(3+(index/2)*2.5).add(right.scale(index%2==0?-1.3:1.3));}
    private boolean spawnFamily(Flight f){
        var boat=EntityTypes.OAK_BOAT.create(f.level,EntitySpawnReason.TRIGGERED);
        if(!insert(f,boat,f.start))return false;
        var santa=EntityTypes.DROWNED.create(f.level,EntitySpawnReason.TRIGGERED);
        if(!insert(f,santa,f.start))return false;
        santa.addEffect(ItemEffectLevels.create(MobEffects.FIRE_RESISTANCE,-1,0,false,false,false));santa.startRiding(boat,true,true);
        for(int i=0;i<6;i++){
            var donkey=EntityTypes.DONKEY.create(f.level,EntitySpawnReason.TRIGGERED);
            if(!insert(f,donkey,f.start.add(donkeyOffset(f,i))))return false;
            donkey.setTamed(true);donkey.entityTags().add("christmas_donkey");
            donkey.setLeashedTo(boat,true);
        }
        float yaw=(float)Math.toDegrees(Math.atan2(-f.direction.x,f.direction.z));for(var body:f.family)body.setYRot(yaw);
        return true;
    }
    private void gift(Flight f,Vec3 at){
        var random=f.level.getRandom();
        double angle=random.nextDouble()*2*Math.PI,radius=4*Math.sqrt(random.nextDouble());
        at=at.add(Math.cos(angle)*radius,0,Math.sin(angle)*radius);
        var display=new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY,f.level);display.setItemStack(new ItemStack(Items.CHEST));
        display.setItemTransform(ItemDisplayContext.FIXED);display.setPosRotInterpolationDuration(1);
        if(insert(f,display,at)){f.family.remove(display);f.gifts.add(new Gift(display));}
    }
    public void tick(){
        int now=game.server().getTickCount();if(lastTick==now)return;lastTick=now;
        advance();
    }
    /** A single normal simulation step; native checks drive this finite clock without sleeping. */
    void advance(){
        if(!game.playing()||game.stage()==GameController.Stage.ENDING||game.maps().busy()){stop();return;}
        for(var f:List.copyOf(flights)){
            var owner=f.author;
            if(!game.items().currentEpoch(f.epoch)||!f.ended&&f.family.stream().anyMatch(Entity::isRemoved)){
                cleanup(f,false);flights.remove(f);continue;}
            if(!game.server().tickRateManager().runsNormally()||game.items().timeStop().stopped(f.level))continue;
            if(!f.ended){
                var at=position(f.start,f.direction,++f.age);
                boolean available=resident(f.level,at);
                var motion=at.subtract(f.family.getFirst().position());
                for(int i=0;i<f.family.size()&&available;i++){
                    var from=f.family.get(i).position();
                    var to=i==0?at:i==1?from.add(motion):at.add(donkeyOffset(f,i-2));
                    available=resident(f.level,to)&&!Double.isFinite(game.items().magic().suppressionFraction(f.level,from,to));
                }
                if(!available){cleanup(f,false);flights.remove(f);continue;}
                var boat=f.family.get(0);boat.setPos(at);boat.setDeltaMovement(Vec3.ZERO);
                for(int i=0;i<6;i++){var donkey=f.family.get(i+2);donkey.setPos(at.add(donkeyOffset(f,i)));donkey.setDeltaMovement(Vec3.ZERO);}
                // 0.7 per tick is seven times the former 0.5 every five ticks, without clustered bursts.
                if(f.level.getRandom().nextInt(10)<7)gift(f,at);
                if(f.age>=DURATION){finishFamily(f,true);f.ended=true;}
            }
            for(var g:List.copyOf(f.gifts)){
                if(g.body.isRemoved()){f.gifts.remove(g);continue;}
                var from=g.body.position();var to=from.add(0,-giftStep(++g.age),0);
                if(g.age>240||!resident(f.level,to)){g.body.discard();f.gifts.remove(g);continue;}
                var hit=f.level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,g.body));
                // A field behind the impact surface must not intercept this gift.
                if(Double.isFinite(game.items().magic().suppressionFraction(f.level,from,hit.getLocation()))){
                    g.body.discard();f.gifts.remove(g);continue;
                }
                if(hit.getType()==HitResult.Type.BLOCK){g.body.discard();f.gifts.remove(g);impact(f,owner,hit.getLocation());}
                else g.body.setPos(to);
            }
            if(f.ended&&f.gifts.isEmpty())flights.remove(f);
        }
    }
    private void impact(Flight f,ServerPlayer owner,Vec3 at){
        f.level.sendParticles(ParticleTypes.EXPLOSION,at.x,at.y,at.z,1,0,0,0,0);
        LbcOverload.sound(f.level,at,"minecraft:entity.generic.explode",1,1,64,0);
        var raw=new DamageSource(f.level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DamageTypes.FALLING_ANVIL));
        var damage=game.items().indirectKills().captureDamage(raw,game.items().indirectKills().wildCause(owner));
        for(var body:f.level.getEntitiesOfClass(LivingEntity.class,new AABB(at,at).inflate(1.5),e->e.isAlive()&&game.items().wands().projectileTarget(owner,e)))
            body.hurtServer(f.level,damage,12);
        outcome(f,owner,at,f.level.getRandom().nextInt(4));
    }
    /** Outcome selection stays equiprobable; this finite operation also admits native branch verification. */
    void outcome(Flight f,ServerPlayer owner,Vec3 at,int selected){
        switch(selected){
            case 0->{var tnt=new PrimedTnt(f.level,at.x,at.y+.1,at.z,null);tnt.setFuse(40);publishHazard(f,tnt,at.add(0,.1,0));}
            case 1->luckyMob(f,at.add(0,.1,0),Gifts.MOBS.get(f.level.getRandom().nextInt(Gifts.MOBS.size())));
            case 2->game.items().chaosTraps().spawnSanta(f.level,owner,at.add(0,.1,0),
                    Gifts.TRAPS.get(f.level.getRandom().nextInt(Gifts.TRAPS.size())));
            case 3->{for(var stack:publicLoot(f.level,owner,at)){
                var item=new ItemEntity(f.level,at.x,at.y+.1,at.z,stack);item.setDefaultPickUpDelay();
                game.items().markCurrentItemEpoch(item);f.level.addFreshEntity(item);}}
            default->throw new IllegalArgumentException("Santa outcome 0..3");
        }
    }
    private void publishHazard(Flight f,Entity body,Vec3 at){
        body.setPos(at);game.items().markCurrentItemEpoch(body);game.items().spellSources().unowned(body);
        if(body instanceof Mob){body.entityTags().add("skywars2.players_only_trap");((Mob)body).setPersistenceRequired();}
        if(!f.level.addFreshEntity(body))body.discard();
    }
    static boolean ordinaryGift(ItemStack stack){
        return !stack.isEmpty()&&ItemData.intValue(stack,"drop",0)!=1&&!LbcSpecialDrops.nativeRecognized(stack);
    }
    private List<ItemStack> publicLoot(ServerLevel level,ServerPlayer owner,Vec3 at){
        // The public pool also contains auto-activating tokens. Never let a
        // second route back to unrestricted traps bypass the Santa pool.
        for(int i=0;i<5;i++){
            var stacks=game.lbc().rollTable(level,at,owner,"lbc:uniform/custom");
            if(!stacks.isEmpty()&&stacks.stream().allMatch(LbcSantaContract::ordinaryGift))return stacks;
        }
        return game.lbc().rollTable(level,at,owner,"lbc:items/heart_apple");
    }
    void luckyMob(Flight f,Vec3 at,Kind kind){
        if(!Gifts.MOBS.contains(kind))return;
        var egg=new ItemStack(kind.item());
        var data=egg.get(DataComponents.ENTITY_DATA);
        if(data==null||!(data.type().create(f.level,EntitySpawnReason.TRIGGERED) instanceof Mob mob))return;
        mob.load(TagValueInput.create(ProblemReporter.DISCARDING,f.level.registryAccess(),data.copyTagWithoutId()));
        // Check the configured actor before registering any AI or body. Some
        // lucky bosses use the same underlying vanilla entity as small mobs.
        if(!mob.isAlive()||mob.getMaxHealth()>100||mob.getHealth()>100){mob.discard();return;}
        mob.setPos(at);
        LbcSpecialEggs.adopt(game,mob,null,egg);
        publishHazard(f,mob,at);
    }
    private void cleanup(Flight f,boolean finale){
        for(var g:f.gifts)g.body.discard();f.gifts.clear();
        finishFamily(f,finale);
    }
    private void finishFamily(Flight f,boolean finale){
        if(finale){
            // Snapshot all seven centers first: one blast may kill a neighboring donkey, whose own blast still follows.
            var centers=f.family.stream().filter(LivingEntity.class::isInstance).map(Entity::position).toList();
            var cause=game.items().indirectKills().wildCause(f.author);
            game.items().indirectKills().trapChanges(f.level,cause,()->{
                for(var at:centers)f.level.explode(null,at.x,at.y,at.z,2,net.minecraft.world.level.Level.ExplosionInteraction.TNT);
            });
        }
        for(var body:f.family){
            if(finale&&body instanceof LivingEntity living&&!body.isRemoved()){
                living.kill(f.level);
            }
            if(!body.isRemoved())body.discard();
        }
        f.family.clear();
    }
    public void forget(ServerPlayer owner){/* Accepted flights and released gifts survive their caster. */}
    public void stop(){for(var f:flights)cleanup(f,false);flights.clear();lastTick=Integer.MIN_VALUE;}
    public int count(){return flights.size();}
    public List<Entity> snapshot(){var out=new ArrayList<Entity>();for(var f:flights){out.addAll(f.family);for(var g:f.gifts)out.add(g.body);}return List.copyOf(out);}
    private static final class Contract extends SimplePolymerItem {
        Contract(Properties properties){super(properties,Items.PAPER,true);}
        // Central item dispatch enforces the same right-click admission for real and restored legacy stacks.
        @Override public InteractionResult use(net.minecraft.world.level.Level level,Player player,InteractionHand hand){return InteractionResult.FAIL;}
    }
}
