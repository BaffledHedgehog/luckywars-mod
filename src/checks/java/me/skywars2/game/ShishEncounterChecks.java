package me.skywars2.game;
import me.skywars2.SkyWars2;
import me.skywars2.game.entities.mobs.LbcShishEncounter;
import me.skywars2.game.items.wands.LbcFartus;
import me.skywars2.game.items.wands.LbcLibrarySpells;
import me.skywars2.game.items.wands.LbcWands;
import me.skywars2.game.match.events.LbcApocalypseEvents;
import me.skywars2.game.world.maps.MapManager;
import me.skywars2.mixin.entities.ActorCheckpointAccess;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
/** Native encounter callbacks and real server ticks; no production clock is advanced by this fixture. */
public final class ShishEncounterChecks {
    private ShishEncounterChecks(){}
    private static void require(boolean ok,String why){if(!ok)throw new IllegalStateException("Shish encounters: "+why);}
    private static java.lang.reflect.Field field(Object value,String name){for(Class<?> t=value.getClass();t!=null;t=t.getSuperclass())try{var f=t.getDeclaredField(name);f.setAccessible(true);return f;}catch(NoSuchFieldException ignored){}throw new IllegalStateException(name);}
    private static Object read(Object v,String n){try{return field(v,n).get(v);}catch(IllegalAccessException e){throw new IllegalStateException(e);}}
    private static void set(Object v,String n,Object x){try{field(v,n).set(v,x);}catch(IllegalAccessException e){throw new IllegalStateException(e);}}
    private static final class Wire extends net.minecraft.network.Connection {
        final List<net.minecraft.network.protocol.Packet<?>> packets=new ArrayList<>();ClientboundPlayerPositionPacket position;
        Wire(){super(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);}
        @Override public boolean isConnecting(){return false;}
        @Override public boolean isConnected(){return true;}
        @Override public boolean isMemoryConnection(){return true;}
        @Override public void send(net.minecraft.network.protocol.Packet<?> packet,io.netty.channel.ChannelFutureListener listener,boolean flush){packets.add(packet);if(packet instanceof ClientboundPlayerPositionPacket p)position=p;}
        @Override public void flushChannel(){}
    }
    public static final class Client implements AutoCloseable {
        final GameController game;final ServerPlayer player;final net.minecraft.server.network.ServerGamePacketListenerImpl previous,listener;final Wire wire=new Wire();
        public Client(GameController game,ServerPlayer player){this.game=game;this.player=player;previous=player.connection;listener=new net.minecraft.server.network.ServerGamePacketListenerImpl(game.server(),wire,player,new net.minecraft.server.network.CommonListenerCookie(player.getGameProfile(),0,player.clientInformation(),false));set(wire,"packetListener",listener);listener.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());listener.teleport(player.getX(),player.getY(),player.getZ(),player.getYRot(),player.getXRot());ack();game.server().getConnection().getConnections().add(wire);}
        public void ack(){listener.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());if(read(listener,"awaitingPositionFromClient")!=null){require(wire.position!=null,"actual teleport packet");listener.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(wire.position.id(),player.getX(),player.getY(),player.getZ(),player.getYRot(),player.getXRot()));}require(listener.hasClientLoaded()&&!player.isChangingDimension()&&read(listener,"awaitingPositionFromClient")==null,"loaded native listener");}
        int updates(){return (Integer)read(listener,"tickCount");}
        ClientboundPlayerPositionPacket lastPosition(){return wire.position;}
        List<net.minecraft.network.protocol.Packet<?>> packets(){return List.copyOf(wire.packets);}
        public void close(){game.server().getConnection().getConnections().remove(wire);player.connection=previous;previous.resetPosition();}
    }
    /** Capture mutable author state touched by real damage, jumping, equipment and scheduled player ticks. */
    static final class State {
        final ServerPlayer player;final GameChecks.WandThirdPlayerState state;final boolean ground,sprint,shift;final Vec3 known;final net.minecraft.world.entity.Pose pose;final Entity camera;
        final net.minecraft.world.entity.ai.attributes.AttributeMap attributes=new net.minecraft.world.entity.ai.attributes.AttributeMap(net.minecraft.world.entity.ai.attributes.DefaultAttributes.getSupplier(EntityTypes.PLAYER));
        final Map<net.minecraft.stats.Stat<?>,Integer> stats=new LinkedHashMap<>();final Map<net.minecraft.world.scores.Objective,Integer> scores=new LinkedHashMap<>();
        final Map<java.lang.reflect.Field,Object> values=new LinkedHashMap<>(),combat=new LinkedHashMap<>(),food=new LinkedHashMap<>(),profile=new LinkedHashMap<>();
        final Map<net.minecraft.advancements.AdvancementHolder,Set<String>> advancements=new LinkedHashMap<>();final Map<EquipmentSlot,ItemStack> equipment=new EnumMap<>(EquipmentSlot.class);
        State(GameController game,ServerPlayer p){player=p;require(!p.isUsingItem(),"fixture starts with idle hands");state=new GameChecks.WandThirdPlayerState(p,game.items().mana());ground=p.onGround();sprint=p.isSprinting();shift=p.isShiftKeyDown();known=p.getKnownMovement();pose=p.getPose();camera=p.getCamera();
            for(var h:net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE.listElements().toList()){var a=p.getAttribute(h);if(a!=null)attributes.getInstance(h).replaceFrom(a);}
            for(var id:net.minecraft.core.registries.BuiltInRegistries.CUSTOM_STAT){var s=Stats.CUSTOM.get(id);stats.put(s,p.getStats().getValue(s));}for(var type:List.of(Stats.ITEM_USED,Stats.ITEM_BROKEN))for(var item:net.minecraft.core.registries.BuiltInRegistries.ITEM){var s=type.get(item);stats.put(s,p.getStats().getValue(s));}
            var skeletonKills=Stats.ENTITY_KILLED.get(EntityTypes.SKELETON);stats.put(skeletonKills,p.getStats().getValue(skeletonKills));
            for(var objective:game.server().getScoreboard().getObjectives()){var score=game.server().getScoreboard().getPlayerScoreInfo(p,objective);if(score!=null)scores.put(objective,score.value());}
            for(var a:game.server().getAdvancements().getAllAdvancements()){var done=new HashSet<String>();p.getAdvancements().getOrStartProgress(a).getCompletedCriteria().forEach(done::add);advancements.put(a,done);}
            for(var name:List.of("attackStrengthTicker","itemSwapTicker","xxa","yya","zza","jumping","yHeadRot","yHeadRotO","hurtTime","hurtDuration","lastHurt","lastDamageStamp","lastDamageSource","lastRecordedFoodLevel","lastSentFood","lastFoodSaturationZero","lastSentHealth","lastRecordedHealthAndAbsorption"))values.put(field(p,name),read(p,name));
            try{for(var f:p.getCombatTracker().getClass().getDeclaredFields())if(!java.lang.reflect.Modifier.isStatic(f.getModifiers())){f.setAccessible(true);var v=f.get(p.getCombatTracker());if(v instanceof List<?> list)combat.put(f,new ArrayList<>(list));else if(!java.lang.reflect.Modifier.isFinal(f.getModifiers()))combat.put(f,v);}for(var f:p.getFoodData().getClass().getDeclaredFields())if(!java.lang.reflect.Modifier.isStatic(f.getModifiers())){f.setAccessible(true);food.put(f,f.get(p.getFoodData()));}for(var f:game.players().get(p.getUUID()).getClass().getFields())if(!java.lang.reflect.Modifier.isStatic(f.getModifiers())){var v=f.get(game.players().get(p.getUUID()));profile.put(f,v instanceof int[] a?a.clone():v instanceof Set<?> s?new HashSet<>(s):v);}for(var entry:((Map<?,?>)read(p,"lastEquipmentItems")).entrySet())equipment.put((EquipmentSlot)entry.getKey(),((ItemStack)entry.getValue()).copy());}catch(IllegalAccessException e){throw new IllegalStateException(e);}
        }
        @SuppressWarnings({"rawtypes","unchecked"}) void restore(GameController game){state.restore(game);player.getAttributes().assignAllValues(attributes);player.setHealth(state.health);player.setAbsorptionAmount(state.absorption);player.setOnGround(ground);player.setSprinting(sprint);player.setShiftKeyDown(shift);player.setKnownMovement(known);player.setPose(pose);stats.forEach((s,v)->player.getStats().setValue(player,s,v));for(var o:game.server().getScoreboard().getObjectives())if(scores.containsKey(o))game.server().getScoreboard().getOrCreatePlayerScore(player,o,true).set(scores.get(o));else game.server().getScoreboard().resetSinglePlayerScore(player,o);advancements.forEach((a,done)->{for(var key:a.value().criteria().keySet())if(done.contains(key))player.getAdvancements().award(a,key);else player.getAdvancements().revoke(a,key);});
            try{for(var e:values.entrySet())e.getKey().set(player,e.getValue());for(var e:combat.entrySet())if(e.getValue() instanceof List old){var current=(List)e.getKey().get(player.getCombatTracker());current.clear();current.addAll(old);}else e.getKey().set(player.getCombatTracker(),e.getValue());for(var e:food.entrySet())e.getKey().set(player.getFoodData(),e.getValue());for(var e:profile.entrySet())e.getKey().set(game.players().get(player.getUUID()),e.getValue());var equipmentMap=(Map<EquipmentSlot,ItemStack>)read(player,"lastEquipmentItems");equipmentMap.clear();equipment.forEach((s,i)->equipmentMap.put(s,i.copy()));}catch(IllegalAccessException e){throw new IllegalStateException(e);}player.setCamera(camera);
        }
    }

    private static void restored(State saved){var p=saved.player;var old=saved.state;var a=p.getAbilities();require(a.invulnerable==old.abilitiesInvulnerable&&a.mayfly==old.mayFly&&a.flying==old.flying&&a.instabuild==old.instabuild&&a.mayBuild==old.mayBuild,"teardown restores exact borrowed native abilities including invulnerable="+old.abilitiesInvulnerable);require(p.gameMode()==old.mode&&p.noPhysics==old.noPhysics&&p.isNoGravity()==old.noGravity,"teardown restores native mode/physics");require(p.getInvulnerableTime()==old.invulnerable&&p.damageCooldownTime==old.damageCooldown,"teardown restores original damage immunity timers");require(p.entityTags().equals(old.tags),"teardown restores exact borrowed role/protection tags");}
    private static void equipmentUpdate(LivingEntity entity){try{var method=LivingEntity.class.getDeclaredMethod("detectEquipmentUpdates");method.setAccessible(true);method.invoke(entity);}catch(ReflectiveOperationException error){throw new IllegalStateException(error);}}
    private static final class AmmoRandom implements AutoCloseable {
        final net.minecraft.server.level.ServerLevel level;final Object previous;int selections,counts;
        AmmoRandom(net.minecraft.server.level.ServerLevel level){
            this.level=level;previous=read(level,"random");
            set(level,"random",java.lang.reflect.Proxy.newProxyInstance(net.minecraft.util.RandomSource.class.getClassLoader(),
                    new Class<?>[]{net.minecraft.util.RandomSource.class},(proxy,method,args)->{
                        if(method.getName().equals("nextInt")&&args!=null&&args.length==1
                                &&(args[0].equals(7)||args[0].equals(2))
                                &&StackWalker.getInstance().walk(frames->frames.anyMatch(frame->frame.getClassName().startsWith("net.minecraft.world.level.storage.loot.")))){
                            if(args[0].equals(7)){selections++;return 0;}
                            return counts++%2;
                        }
                        try{return method.invoke(previous,args);}
                        catch(java.lang.reflect.InvocationTargetException error){throw error.getCause();}
                    }));
        }
        public void close(){set(level,"random",previous);}
    }
    private static final class Fixture implements AutoCloseable {
        final GameController game;ServerPlayer owner,beta;State saved,otherSaved;Client client,other;SauvojenMeditationChecks.Attribution attribution;
        net.minecraft.server.level.ServerLevel level;Vec3 origin;boolean closed,prepared,stopOwned;int start,phase,stage,fall;
        final Set<Long> forced=new LinkedHashSet<>();final Map<BlockPos,MapManager.BlockSnapshot> terrain=new LinkedHashMap<>();
        final Set<Entity> owned=Collections.newSetFromMap(new IdentityHashMap<>());final Set<LbcWands.ElectroTrace> traces=Collections.newSetFromMap(new IdentityHashMap<>());
        final Map<String,Map<net.minecraft.world.scores.Objective,Integer>> globals=new LinkedHashMap<>();
        Display.ItemDisplay crate;ItemStack egg,katana,yellow,supplyContents;net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball ball;
        net.minecraft.world.entity.animal.cow.Cow victim;Vec3 yellowOrigin;boolean yellowIssued;
        ArmorStand convertedStand;Skeleton regularCyborg;Vec3 cyborgHome,wyvernTakeoff;
        int wyvernOwnerPackets,wyvernObserverPackets,scrollOwnerPackets,scrollObserverPackets;
        Object originalShieldRandom;BlockPos scrollWall;int scrollShieldTicks;
        final Set<Entity> beforeScroll=Collections.newSetFromMap(new IdentityHashMap<>());
        Fixture(GameController game){this.game=game;}
        void initialize(){
            owner=Objects.requireNonNull(game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha")));beta=Objects.requireNonNull(game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestBeta")));
            require(game.playing()&&game.canUseGameplayItems(owner)&&game.canUseGameplayItems(beta)&&owner.level()==beta.level()&&owner.containerMenu==owner.inventoryMenu&&beta.containerMenu==beta.inventoryMenu,"actual active idle native participants");
            require(game.items().shishEncounter().actorCount()==0&&game.items().wands().electroSnapshot().isEmpty()&&game.items().apocalypseEvents().snapshot().isEmpty()&&game.items().apocalypseEvents().terrainCount()==0&&game.items().apocalypseActors().count()==0&&!game.items().timeStop().stopped(owner.level()),"exclusive empty encounter/electrical services and no borrowed TimeStop");
            require(game.items().psycho().effectCount()==0,"no borrowed Psycho target effects");saved=new State(game,owner);otherSaved=new State(game,beta);attribution=new SauvojenMeditationChecks.Attribution(game,List.of(owner,beta));
            for(var name:List.of("*id.cloud","ranked")){var values=new LinkedHashMap<net.minecraft.world.scores.Objective,Integer>();var holder=net.minecraft.world.scores.ScoreHolder.forNameOnly(name);for(var objective:game.server().getScoreboard().getObjectives()){var value=game.server().getScoreboard().getPlayerScoreInfo(holder,objective);if(value!=null)values.put(objective,value.value());}globals.put(name,values);}
            level=owner.level();origin=new Vec3(Math.floor(owner.getX())+128.5,Math.min(224,level.getMaxY()-48),Math.floor(owner.getZ())+.5);
            for(var p:game.server().getPlayerList().getPlayers())if(p!=owner&&p!=beta&&p.level()==level)require(p.position().distanceToSqr(origin)>64*64,"isolated native fixture away from other players");
            var center=BlockPos.containing(origin);for(int x=(center.getX()-24)>>4;x<=(center.getX()+24)>>4;x++)for(int z=(center.getZ()-24)>>4;z<=(center.getZ()+24)>>4;z++){if(level.setChunkForced(x,z,true))forced.add(net.minecraft.world.level.ChunkPos.pack(x,z));level.getChunk(x,z);}
            for(var pos:BlockPos.betweenClosed(center.offset(-16,-2,-16),center.offset(16,12,16))){require(level.getBlockState(pos).isAir(),"bounded empty native terrain "+pos);terrain.put(pos.immutable(),game.maps().snapshot(level,pos));}
            for(int x=-16;x<=16;x++)for(int z=-16;z<=16;z++)level.setBlock(center.offset(x,-1,z),Blocks.STONE.defaultBlockState(),818);
            client=new Client(game,owner);other=new Client(game,beta);prepared=true;reset();
            for(var item:game.lbc().rollTable(level,origin,owner,"lbc:cyborgboss"))if(LbcFartus.data(item).getIntOr("supply_beacon",0)==1){egg=item.copy();break;}
            require(egg!=null&&egg.is(Items.PANDA_SPAWN_EGG)&&egg.has(DataComponents.ENTITY_DATA)&&Identifier.parse("lbc:supply_beacon").equals(egg.get(DataComponents.ITEM_MODEL)),"actual native cyborgboss beacon carrier/components");
            for(var item:game.lbc().rollTable(level,origin,owner,"lbc:yellow_lightning"))if(LbcFartus.data(item).getIntOr("yellow_lightning",0)==1){yellow=item.copy();break;}
            require(yellow!=null,"actual native yellow_lightning raw source leaf");
            var held=egg.copy();held.setCount(2);owner.setItemInHand(InteractionHand.MAIN_HAND,held);var anchor=center.offset(5,-1,0);var hit=new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(anchor).add(0,.5,0),net.minecraft.core.Direction.UP,anchor,false);
            require(net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(owner,level,InteractionHand.MAIN_HAND,hit).consumesAction(),"actual source egg UseBlock callback consumes native action");require(held.getCount()==1&&ItemStack.isSameItemSameComponents(egg,held),"actual source egg exactly one debit, other components immutable");
            var supplies=game.items().shishEncounter().snapshot().stream().filter(Display.ItemDisplay.class::isInstance).map(Display.ItemDisplay.class::cast).toList();require(supplies.size()==1,"one actual native supply display from egg callback");crate=supplies.getFirst();owned.add(crate);DisplayTransformChecks.pose(crate,0,.5f,0,1,1,1);
            require(crate.position().equals(Vec3.atBottomCenterOf(anchor.above()))&&crate.entityTags().contains("supply_drop")&&crate.entityTags().contains("new"),"native clicked/adjacent spawn position and authored display tags");authority(crate);
            var chest=crate.blockPosition().above();
            supplyContents=new ItemStack(Items.DIAMOND,19);
            supplyContents.set(DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal("supply crate impact chest"));
            level.setBlock(chest,Blocks.CHEST.defaultBlockState(),818);
            ((net.minecraft.world.Container)level.getBlockEntity(chest)).setItem(0,supplyContents.copy());
            require(score(crate,"supplyFall")==0,"beacon starts original zero counter, no accelerated fixture clock");fall=0;start=phase=game.server().getTickCount();game.items().timeStop().begin(level,100);stopOwned=true;stage=-1;require(game.items().timeStop().frozen(crate),"native TimeStop captures accepted beacon display");
        }
        int score(Entity entity,String objective){return game.items().mana().score(entity,objective).get();}
        void authority(Entity actor){var source=game.items().spellSources().source(actor);require(source!=null&&source.persistent()&&source.author().equals(owner.getUUID())&&source.cause().friendlyFire()&&game.items().currentEpoch(actor)&&game.items().shishEncounter().cause(actor).equals(source.cause()),"persistent captured WILD author/epoch before native publication");}
        void reset(){
            for(var player:List.of(owner,beta)){player.stopUsingItem();player.removeAllEffects();player.getInventory().clearContent();player.inventoryMenu.getCraftSlots().clearContent();player.containerMenu.setCarried(ItemStack.EMPTY);for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET,EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND))player.setItemSlot(slot,ItemStack.EMPTY);player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);player.getAbilities().invulnerable=false;player.setNoGravity(true);player.setDeltaMovement(Vec3.ZERO);player.setKnownMovement(Vec3.ZERO);player.setSprinting(false);player.setShiftKeyDown(false);player.setOnGround(true);
                for(var tag:List.of("time_stopped","time_stopped_lol","have_stand","spectator","strict_map_object","rcdenyalways","magic_academy","sin_greed_active","nomagic_active","infinite_resistance","infinite_heal","infinite_saturation","yellow_lightning","yellow_lightning_active"))player.entityTags().remove(tag);
                var profile=game.players().get(player.getUUID());profile.lbcSkill=0;profile.lbcTrinket=0;Arrays.fill(profile.trinkets,0);equipmentUpdate(player);player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);player.getAttribute(Attributes.ARMOR).setBaseValue(0);player.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(0);player.setHealth(500);player.setAbsorptionAmount(0);player.setInvulnerableTime(0);player.damageCooldownTime=0;player.clearFire();
            }
            move(owner,origin);move(beta,origin.add(0,0,8));
        }
        void move(ServerPlayer player,Vec3 at){player.teleportTo(level,at.x,at.y,at.z,Set.of(),0,0,true);player.setDeltaMovement(Vec3.ZERO);player.setKnownMovement(Vec3.ZERO);if(player==owner)client.ack();else other.ack();}
        List<Entity> newEntities(Runnable action) {
            var before = Collections.newSetFromMap(new IdentityHashMap<Entity, Boolean>());
            level.getAllEntities().forEach(before::add);
            var published = new ArrayList<Entity>();
            try {
                action.run();
            } finally {
                for (var entity : level.getAllEntities()) {
                    if (before.contains(entity)) continue;
                    published.add(entity);
                    owned.add(entity);
                }
            }
            return published;
        }
        net.minecraft.nbt.CompoundTag nbt(Entity entity){var out=net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,level.registryAccess());entity.saveWithoutId(out);return out.buildResult();}
        void checkSupplyChest() {
            var chest = crate.blockPosition().above();
            require(level.getBlockState(chest).is(Blocks.BARRIER), "actual beacon landing replaces the upper chest cell");
            var dropped = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new AABB(chest).inflate(1), item -> ItemStack.isSameItemSameComponents(supplyContents,item.getItem()));
            owned.addAll(dropped);
            require(dropped.stream().mapToInt(item -> item.getItem().getCount()).sum() == 19,
                    "native beacon landing ejects all contents of the replaced chest exactly once");
            dropped.forEach(Entity::discard);
        }
        void opened(){
            require(level.getBlockState(crate.blockPosition()).is(Blocks.BARRIER)&&level.getBlockState(crate.blockPosition().above()).is(Blocks.BARRIER),"actual source150 placed two strict barrier cells");
            var outputs=game.items().shishEncounter().snapshot();owned.addAll(outputs);var interaction=outputs.stream().filter(e->e.getType()==EntityTypes.INTERACTION).findFirst().orElseThrow();authority(interaction);
            var pedestals=outputs.stream().filter(net.minecraft.world.entity.decoration.ArmorStand.class::isInstance).map(net.minecraft.world.entity.decoration.ArmorStand.class::cast).toList();require(pedestals.size()==2,"actual source200 emits both native pedestal stands");
            for(var pedestal:pedestals){authority(pedestal);require(nbt(pedestal).getIntOr("DisabledSlots",0)==1048623&&pedestal.isInvisible()&&pedestal.isNoGravity(),"source immutable real pedestal configuration");var head=pedestal.getItemBySlot(EquipmentSlot.HEAD);if(LbcShishEncounter.matches(head))katana=head.copy();}
            require(katana!=null&&katana.getCount()==1&&LbcFartus.data(katana).getIntOr("magicwand",0)==1&&katana.get(DataComponents.ATTRIBUTE_MODIFIERS).modifiers().size()==3,"actual source pedestal katana payload, no synthetic flags");
            owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.ARROW,6));move(owner,interaction.position().add(0,0,-2));
            List<Entity> drops;try(var random=new AmmoRandom(level)){
                drops=newEntities(()->require(net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker().interact(owner,level,InteractionHand.MAIN_HAND,interaction,null).consumesAction(),"actual native Interaction arrow conversion callback"));
                require(random.selections==12&&random.counts==12,"actual three native ammo tables each perform four weighted selections and twelve count rolls");
            }
            require(owner.getInventory().countItem(Items.ARROW)==0,"three native two-arrow debits, no duplicate interaction debit");var ammo=drops.stream().filter(net.minecraft.world.entity.item.ItemEntity.class::isInstance).map(net.minecraft.world.entity.item.ItemEntity.class::cast).toList();
            var expected=ammoLeaves();
            require(ammo.size()==1&&ammo.getFirst().getItem().getCount()==18
                    &&expected.stream().anyMatch(source->ItemStack.isSameItemSameComponents(ammo.getFirst().getItem(),source)),
                    "all twelve identical source outputs merge immediately with exactly six of each quantity");
            authority(ammo.getFirst());
            for(var item:ammo){game.items().entityUnloaded(item);item.discard();}
            reset();nativeCyborgs();
            regularCyborg.setNoAi(true);
            move(owner,origin.add(-8,0,0));
            hideCyborg();
        }
        void hideCyborg() {
            var uuid = regularCyborg.getUUID();
            require(level.getEntity(uuid) == regularCyborg, "ordinary Cyborg starts as a visible native body");
            cyborgHome = regularCyborg.position();
            var cold = new Vec3(2304.5, cyborgHome.y, 2304.5);
            require(coldColumn(ChunkPos.containing(BlockPos.containing(cold))), "native hidden test column starts cold");
            regularCyborg.setPos(cold);
            require(nativeCyborgHidden(), "native movement hides the same registered Cyborg without loading a chunk");
            phase = game.server().getTickCount();
            stage = 9;
        }
        boolean coldColumn(ChunkPos chunk) {
            return level.getChunkSource().getChunkNow(chunk.x(), chunk.z()) == null
                    && !level.areEntitiesLoaded(ChunkPos.pack(chunk.x(), chunk.z()));
        }
        boolean nativeCyborgHidden() {
            var uuid = regularCyborg.getUUID();
            var manager = ((ActorCheckpointAccess.LevelEntities) level).skywars2$manager();
            return manager.isLoaded(uuid) && level.getEntity(uuid) == null && regularCyborg.getRemovalReason() == null
                    && coldColumn(regularCyborg.chunkPosition());
        }
        void resumeCyborg() {
            require(nativeCyborgHidden(), "native Cyborg remains registered and hidden after deferred tracking callback");
            require(!game.items().shishEncounter().snapshot().contains(regularCyborg)
                    && score(regularCyborg, "cyborgBossFly") == 50,
                    "hidden Cyborg pauses encounter actions and its exact launch cooldown");
            regularCyborg.setPos(cyborgHome);
            require(!regularCyborg.isRemoved() && level.getEntity(regularCyborg.getUUID()) == regularCyborg
                    && game.items().shishEncounter().snapshot().contains(regularCyborg),
                    "native tracking returns the same Cyborg body to the encounter registry");
            authority(regularCyborg);
            require(score(regularCyborg, "cyborgBossFly") == 50 && regularCyborg.getHealth() == 75,
                    "returning Cyborg retains its exact cooldown and health");
            phase = game.server().getTickCount();
            stage = 4;
        }
        @SuppressWarnings("unchecked") List<ItemStack> ammoLeaves(){
            var table=game.server().reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(Registries.LOOT_TABLE,Identifier.parse("lbc:magnum_ammo")));
            var params=new net.minecraft.world.level.storage.loot.LootParams.Builder(level).withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN,origin).withOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.THIS_ENTITY,owner).create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);var context=new net.minecraft.world.level.storage.loot.LootContext.Builder(params).withOptionalRandomSeed(17).create(Optional.empty());var result=new ArrayList<ItemStack>();
            for(var pool:(List<net.minecraft.world.level.storage.loot.LootPool>)read(table,"pools"))for(var source:pool.entries){var entries=new ArrayList<net.minecraft.world.level.storage.loot.entries.LootPoolEntry>();source.expand(context,entries::add);for(var entry:entries)entry.createItemStack(result::add,context);}require(!result.isEmpty(),"actual native ammo leaves");return result;
        }
        void nativeCyborgs(){
            var authority=new LbcApocalypseEvents.Authority(owner.getUUID(),game.items().indirectKills().wildCause(owner),game.items().epoch());
            var boss=game.items().shishEncounter().spawnCyborg(authority,level,origin.add(10,0,0));require(boss!=null,"actual MK2 native producer");owned.add(boss);boss.setNoAi(true);boss.setNoGravity(true);boss.setYRot(0);boss.setXRot(-90);authority(boss);
            require(boss.getType()==EntityTypes.SKELETON&&boss.getHealth()==75&&boss.getMaxHealth()==75&&boss.isSilent()&&boss.isPersistenceRequired()&&boss.entityTags().contains("mk2")&&nbt(boss).getStringOr("DeathLootTable","").equals("lbc:cyborgboss"),"native75HP source MK2 cyborg traits/deathloot");
            for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET))require(LbcFartus.data(boss.getItemBySlot(slot)).getIntOr("technomk2",0)==1,"actual native MK2 armor leaf "+slot);
            var before=game.items().wands().electroSnapshot();boss.setInvulnerableTime(0);boss.damageCooldownTime=0;require(boss.hurtServer(level,boss.damageSources().playerAttack(owner),1)&&boss.hurtTime==10,"actual native accepted hurt establishes HurtTime10");
            var created=game.items().wands().electroSnapshot().stream().filter(trace->!before.contains(trace)).toList();require(created.size()==4,"native incoming hook releases exactly four shared electrical rays");traces.addAll(created);
            require(created.stream().map(trace->trace.lifetime).sorted().toList().equals(List.of(30,35,40,45)),"source cyborg electrical native lifetimes30/35/40/45");
            for(var trace:created)require(trace.sourcePolicy!=null&&trace.sourcePolicy.persistent()&&trace.sourcePolicy.emitter().equals(boss.getUUID())&&trace.sourcePolicy.author().equals(owner.getUUID())&&trace.cause.equals(authority.cause()),"real electrical emitter versus accepted WILD author");
            game.items().entityUnloaded(boss);boss.discard();
            // Actual vanilla equipment interaction must reach PlayerInteractTrigger after the stand accepts its fourth piece.
            var stand=new ArmorStand(EntityTypes.ARMOR_STAND,level);stand.setPos(origin.add(2,0,0));stand.setNoGravity(true);owned.add(stand);level.addFreshEntity(stand);ItemStack helmet=null;
            for(var entry:Map.of(EquipmentSlot.HEAD,"helmet",EquipmentSlot.CHEST,"chestplate",EquipmentSlot.LEGS,"leggings",EquipmentSlot.FEET,"boots").entrySet()){var items=game.lbc().rollTable(level,origin,owner,"lbc:neko_set_techno/"+entry.getValue());require(!items.isEmpty(),"actual native ordinary Techno source armor "+entry.getValue());if(entry.getKey()==EquipmentSlot.HEAD)helmet=items.getFirst().copy();else stand.setItemSlot(entry.getKey(),items.getFirst().copy());}
            var held=Objects.requireNonNull(helmet);owner.setItemInHand(InteractionHand.MAIN_HAND,held);move(owner,origin);require(level.getWorldBorder().isWithinBounds(stand.blockPosition())&&owner.isWithinEntityInteractionRange(stand.getBoundingBox(),3.0),"actual native packet stand target is within world border and interaction range");var old=game.items().shishEncounter().snapshot();
            var conversion=newEntities(()->owner.connection.handleInteract(new ServerboundInteractPacket(stand.getId(),InteractionHand.MAIN_HAND,new Vec3(0,1.8,0),false)));
            require(conversion.stream().noneMatch(e->e instanceof ItemEntity&&!e.isRemoved()),"source conversion does not duplicate the transferred stand equipment");
            require(owner.getMainHandItem().isEmpty(),"native armor-stand swap transfers the sole helmet out of the actual player hand; held reference is not shrunk: hand="+owner.getMainHandItem()+" sourceRef="+held);require(stand.isRemoved(),"actual completed Techno stand converted after native PlayerInteractTrigger: held="+held+" head="+stand.getItemBySlot(EquipmentSlot.HEAD)+" sourceFlag="+LbcFartus.data(held)+" nativeLoaded="+owner.connection.hasClientLoaded()+" position="+owner.position()+" stand="+stand.position()+" cyborgs="+game.items().shishEncounter().cyborgCount());
            var regular=game.items().shishEncounter().snapshot().stream().filter(e->!old.contains(e)&&e instanceof Skeleton).map(Skeleton.class::cast).findFirst().orElseThrow();owned.add(regular);authority(regular);require(regular.getItemBySlot(EquipmentSlot.HEAD).getCount()==1&&ItemStack.isSameItemSameComponents(regular.getItemBySlot(EquipmentSlot.HEAD),held),"exact original helmet components and one count transferred through native stand into converted boss");require(!regular.entityTags().contains("mk2")&&score(regular,"cyborgBossFly")==50&&regular.getHealth()==75,"distinct ordinary converted native boss initializes source Fly50");for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET))require(LbcFartus.data(regular.getItemBySlot(slot)).getIntOr("techno",0)==1,"all four actual stand armor components copied");
            require(!regular.isNoAi()&&regular.hasEffect(MobEffects.FIRE_RESISTANCE),"ordinary Exoskeleton spawns with native AI and source Fire Resistance");
            waterShort(regular);
            convertedStand=stand;regularCyborg=regular;
        }
        void waterShort(Skeleton regular){
            var service=game.items().armorSets().techno();
            var cause=game.items().shishEncounter().cause(regular);
            // The stand lane shares the snow-covered platform with earlier checks.
            var home=regular.position();
            regular.setPos(home.add(0,12,0));
            var wet=new net.minecraft.world.entity.animal.cow.Cow(EntityTypes.COW,level);
            wet.setPos(regular.position().add(0,0,3));wet.setNoAi(true);owned.add(wet);
            require(level.addFreshEntity(wet),"published water short witness");
            var feet=regular.blockPosition();var target=wet.blockPosition();
            require(level.getBlockState(feet).isAir()&&level.getBlockState(target).isAir(),"empty water short lane");
            var before=game.items().wands().electroSnapshot();float initial=wet.getHealth();float pitch=regular.getXRot();
            try{
                regular.setXRot(-90);
                level.setBlock(target,Blocks.WATER.defaultBlockState(),2);
                service.waterPulse(regular,10,cause);
                require(wet.getHealth()==initial,"dry Cyborg cannot electrocute wet target");
                level.setBlock(feet,Blocks.WATER.defaultBlockState(),2);
                service.waterPulse(regular,9,cause);
                require(regular.getHealth()==75&&wet.getHealth()==initial,"Cyborg respects ten-tick Techno cadence");
                service.waterPulse(regular,10,cause);
                require(regular.getHealth()<75&&wet.getHealth()==initial-6,"native self short and nearby six-point discharge: boss="
                        +regular.getHealth()+" target="+initial+"->"+wet.getHealth()+" water="+level.getBlockState(feet)+"/"+level.getBlockState(target)
                        +" alive="+regular.isAlive()+" valid="+game.items().wands().validRoleTarget(regular,false)
                        +" damage="+regular.getLastDamageSource()+" / "+wet.getLastDamageSource());
                var rays=game.items().wands().electroSnapshot().stream().filter(t->!before.contains(t)).toList();
                traces.addAll(rays);
                require(rays.size()==4&&rays.stream().allMatch(t->t.sourcePolicy!=null
                        &&t.sourcePolicy.emitter().equals(regular.getUUID())&&t.cause.equals(cause)),
                        "accepted electrical short fires one native Cyborg volley with the stand owner's credit");
            }finally{
                wet.discard();regular.setPos(home);regular.setXRot(pitch);regular.setHealth(75);regular.hurtTime=0;
                regular.setInvulnerableTime(0);regular.damageCooldownTime=0;regular.setDeltaMovement(Vec3.ZERO);
                level.setBlock(feet,Blocks.AIR.defaultBlockState(),2);level.setBlock(target,Blocks.AIR.defaultBlockState(),2);
            }
        }
        void wyvernPackets(Client receiver,int from,Vec3 at){
            var sent=receiver.wire.packets.subList(from,receiver.wire.packets.size());
            require(sent.stream().filter(packet->packet instanceof ClientboundLevelParticlesPacket p
                    &&p.particle().getType()==ParticleTypes.CLOUD&&p.count()==1000&&p.overrideLimiter()
                    &&p.x()==at.x&&p.y()==at.y+5&&p.z()==at.z&&p.xDist()==1&&p.yDist()==5&&p.zDist()==1
                    &&p.xMaxSpeed()==.2f).count()==1,"actual Exoskeleton jump sends one forced Wyvern cloud packet");
            require(sent.stream().filter(packet->packet instanceof ClientboundSoundPacket p
                    &&p.getSound().value().location().equals(Identifier.parse("minecraft:entity.ender_dragon.growl"))
                    &&p.getSource()==net.minecraft.sounds.SoundSource.MASTER&&p.getVolume()==4&&p.getPitch()==1).count()==1,
                    "actual Exoskeleton jump sends one authored dragon growl");
        }
        void requireCyborgHurtSound(Client receiver,int from){
            var packets=receiver.wire.packets;
            require(packets.subList(from,packets.size()).stream().filter(packet->packet instanceof ClientboundSoundPacket p
                    &&p.getSound().value().location().equals(Identifier.parse("minecraft:entity.iron_golem.hurt"))
                    &&p.getSource()==net.minecraft.sounds.SoundSource.MASTER&&p.getVolume()==2&&p.getPitch()==1.5f).count()==1,
                    "actual lethal Healing Scroll pulse sends one authored Exoskeleton hit sound");
        }
        void castHealingScroll(){
            require(regularCyborg.isInvertedHealAndHarm()&&regularCyborg.getHealth()==75,
                    "actual converted Exoskeleton is an undamaged native undead");
            var shield=regularCyborg.getEffect(MobEffects.RESISTANCE);
            require(shield!=null&&shield.getAmplifier()==4&&shield.getDuration()>100,
                    "natural Wyvern Resistance V is active before the scroll");
            // Keep the already-proven jumping body in place so that falling cannot kill it before the spell does.
            regularCyborg.setNoAi(true);regularCyborg.setNoGravity(true);regularCyborg.setDeltaMovement(Vec3.ZERO);
            // Do not let independent random helmet refreshes hide the moment the actual Wyvern shield elapses.
            originalShieldRandom=read(level,"random");
            var delegated=originalShieldRandom;
            set(level,"random",java.lang.reflect.Proxy.newProxyInstance(net.minecraft.util.RandomSource.class.getClassLoader(),
                    new Class<?>[]{net.minecraft.util.RandomSource.class},(proxy,method,args)->{
                        if(method.getName().equals("nextFloat")&&StackWalker.getInstance().walk(frames->frames.anyMatch(frame->
                                frame.getClassName().equals(LbcShishEncounter.class.getName())&&frame.getMethodName().equals("cyborg"))))return .5f;
                        try{return method.invoke(delegated,args);}
                        catch(java.lang.reflect.InvocationTargetException error){throw error.getCause();}
                    }));
            level.getAllEntities().forEach(beforeScroll::add);
            move(owner,regularCyborg.position().add(-4,0,-4));
            scrollWall=BlockPos.containing(owner.getEyePosition().add(0,0,5));
            require(terrain.containsKey(scrollWall)&&level.getBlockState(scrollWall).isAir(),"owned empty Healing Scroll terminal lane");
            level.setBlock(scrollWall,Blocks.STONE.defaultBlockState(),818);
            var scroll=game.lbc().rollTable(level,owner.position(),owner,"lbc:item_defs/lbc/healarea__94a3e1e788aa").getFirst();
            require(LbcLibrarySpells.matchesRawRaycast(scroll)&&LbcFartus.data(scroll).getIntOr("heal1",0)==1,"real stock Healing Scroll loot");
            owner.setItemInHand(InteractionHand.MAIN_HAND,scroll.copyWithCount(2));
            require(net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.invoker().interact(owner,level,InteractionHand.MAIN_HAND).consumesAction(),
                    "actual Healing Scroll callback targets the wall beside the shielded boss");
        }
        void restoreShieldRandom(){
            if(originalShieldRandom==null)return;
            set(level,"random",originalShieldRandom);originalShieldRandom=null;
        }
        void collectScrollDrops(){
            if(scrollWall==null)return;
            for(var actor:level.getAllEntities())if(!beforeScroll.contains(actor)
                    &&(actor instanceof ItemEntity||actor instanceof ExperienceOrb)
                    &&actor.position().distanceToSqr(regularCyborg.position())<=100)owned.add(actor);
        }
        void katana(){
            reset();owner.setItemInHand(InteractionHand.MAIN_HAND,katana.copy());equipmentUpdate(owner);game.items().mana().score(owner,"swordcharging6").set(0);game.items().mana().score(owner,"swordcharged6").set(0);
            var cow=new net.minecraft.world.entity.animal.cow.Cow(EntityTypes.COW,level);cow.setPos(origin.add(0,0,2));cow.setNoAi(true);cow.setNoGravity(true);cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);cow.setHealth(1000);level.addFreshEntity(cow);owned.add(cow);
            game.items().shishEncounter().seedMovement(owner);
            float standingDamage=0;
            for(int n=0;n<3;n++){
                set(owner,"attackStrengthTicker",200);cow.setInvulnerableTime(0);cow.damageCooldownTime=0;
                float before=cow.getHealth();owner.attack(cow);standingDamage=before-cow.getHealth();
                require(standingDamage>0,"actual accepted native katana melee "+n);
            }
            require(score(owner,"swordcharging6")==0&&score(owner,"swordcharged6")==5,"three actual native melee callbacks grant exactly five uses");
            int beforeTick=game.server().getTickCount();
            int beforeZ=score(owner,"z"),beforeSleep=score(owner,"sleep_time");
            var motion=new Vec3(.31,-.27,.43);owner.setDeltaMovement(motion);var from=owner.position();int count=owner.getMainHandItem().getCount();require(net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.invoker().interact(owner,level,InteractionHand.MAIN_HAND).consumesAction(),"actual native raw katana use callback");
            require(owner.position().distanceTo(from.add(0,0,5))<1e-6&&owner.getDeltaMovement().equals(motion)&&owner.getMainHandItem().getCount()==count&&score(owner,"swordcharged6")==4,"native use moves forward5, retains full XYZ motion, spends exactly one charge/no item");client.ack();
            var movement=owner.getMainHandItem().get(DataComponents.ATTRIBUTE_MODIFIERS).modifiers().stream().filter(e->e.attribute().equals(Attributes.MOVEMENT_SPEED)).findFirst().orElseThrow();require(Math.abs(movement.modifier().amount()-.07)<1e-8,"source charge resets movement.05 then native ability adds.02");

            cow.setPos(owner.position().add(0,0,2));cow.setDeltaMovement(Vec3.ZERO);
            owner.setOnGround(true);owner.fallDistance=0;
            set(owner,"attackStrengthTicker",200);cow.setInvulnerableTime(0);cow.damageCooldownTime=0;
            require(owner.isWithinEntityInteractionRange(cow.getBoundingBox(),0),"phase hit target inside native range");
            float beforeHit=cow.getHealth();
            owner.connection.handleAttack(new net.minecraft.network.protocol.game.ServerboundAttackPacket(cow.getId()));
            float phaseDamage=beforeHit-cow.getHealth();
            require(Math.abs(phaseDamage-standingDamage-365)<.001f,
                    "same-tick native phase hit adds the exact 365 damage for a five-block delta, standing="+standingDamage+" phase="+phaseDamage);
            require(game.server().getTickCount()==beforeTick&&score(owner,"speed")==0&&score(owner,"z")==beforeZ
                            &&score(owner,"sleep_time")==beforeSleep,
                    "native attack measures pending displacement without advancing movement or sleep scores");

            owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.STICK));equipmentUpdate(owner);
            owner.setOnGround(true);owner.fallDistance=0;
            set(owner,"attackStrengthTicker",200);cow.setInvulnerableTime(0);cow.damageCooldownTime=0;
            float beforeStick=cow.getHealth();
            owner.connection.handleAttack(new net.minecraft.network.protocol.game.ServerboundAttackPacket(cow.getId()));
            float stickDamage=beforeStick-cow.getHealth();
            require(stickDamage>0&&stickDamage<4,"a same-tick swap to an ordinary item cannot retain the katana bonus");
            game.items().shishEncounter().sampleMovement(owner);
            require(score(owner,"speed")==500&&score(owner,"z")==beforeZ+500,
                    "next ordinary motion sample processes the exact pending displacement");
            cow.discard();
        }
        void beginYellow(){reset();owner.setItemInHand(InteractionHand.MAIN_HAND,yellow.copy());equipmentUpdate(owner);require(owner.entityTags().contains("yellow_lightning_active")&&owner.entityTags().contains("yellow_lightning"),"actual equipment callback admits authored hotbar/weapon passive");yellowOrigin=origin;phase=game.server().getTickCount();stage=1;}
        boolean step(){client.ack();other.ack();int elapsed=game.server().getTickCount()-phase;require(game.server().getTickCount()-start<590,"bounded actual native tick timeout");
            if(stage==-1){if(elapsed<5)return false;require(score(crate,"supplyFall")==0&&crate.entityTags().contains("new"),"five real TimeStop ticks pause native pending supply clock");game.items().timeStop().end(level);stopOwned=false;phase=game.server().getTickCount();stage=0;return false;}
            if(stage==0){int now=score(crate,"supplyFall");require(now>=fall&&now-fall<=2,"actual one-crate source scheduled tick plus one-second fanout");if(fall<150&&now>=150)checkSupplyChest();fall=now;if(crate.entityTags().contains("new")){require(elapsed<240,"actual native beacon reaches source200 without synthetic clock");return false;}require(now==200,"actual source200 opens once");opened();return false;}
            if(stage==9){if(elapsed<2)return false;resumeCyborg();return false;}
            if(stage==4){
                int cooldown=score(regularCyborg,"cyborgBossFly");
                require(cooldown==Math.max(0,50-elapsed)&&!regularCyborg.hasEffect(MobEffects.LEVITATION),
                        "ordinary Exoskeleton counts down source50 and waits at zero with no nearby players");
                if(elapsed<53)return false;
                move(owner,regularCyborg.position().add(-2.25,0,0));
                regularCyborg.setNoAi(false);
                wyvernOwnerPackets=client.wire.packets.size();wyvernObserverPackets=other.wire.packets.size();
                phase=game.server().getTickCount();stage=5;return false;
            }
            if(stage==5){
                var flight=regularCyborg.getEffect(MobEffects.LEVITATION);
                require(elapsed==1&&flight!=null&&flight.getAmplifier()==30&&flight.getDuration()==20
                        &&score(regularCyborg,"cyborgBossFly")==199,"first native tick in three-block range starts source Wyvern lift");
                wyvernTakeoff=regularCyborg.position();
                wyvernPackets(client,wyvernOwnerPackets,wyvernTakeoff);wyvernPackets(other,wyvernObserverPackets,wyvernTakeoff);
                phase=game.server().getTickCount();stage=6;return false;
            }
            if(stage==6){
                if(elapsed<6)return false;
                require(regularCyborg.getY()>wyvernTakeoff.y+.5&&regularCyborg.getDeltaMovement().y>0,
                        "converted native Exoskeleton physically rises under real movement ticks");
                require(convertedStand.getRemovalReason()==Entity.RemovalReason.KILLED,
                        "source stand conversion completes with native /kill, including the stand death game event");
                castHealingScroll();phase=game.server().getTickCount();stage=7;return false;
            }
            if(stage==7){
                if(owner.getMainHandItem().getCount()==2){require(elapsed<20,"actual Healing Scroll ray reaches nearby terrain");return false;}
                var pulse=regularCyborg.getEffect(MobEffects.INSTANT_HEALTH);
                var shield=regularCyborg.getEffect(MobEffects.RESISTANCE);
                require(owner.getMainHandItem().getCount()==1&&pulse!=null&&pulse.getAmplifier()==4&&pulse.getDuration()>=199
                        &&shield!=null&&shield.getAmplifier()==4&&regularCyborg.getHealth()==75,
                        "one scroll applies native Health V without damaging the shielded Exoskeleton");
                scrollShieldTicks=shield.getDuration();
                scrollOwnerPackets=client.wire.packets.size();scrollObserverPackets=other.wire.packets.size();
                game.maps().restoreSnapshot(level,scrollWall,terrain.get(scrollWall));
                phase=game.server().getTickCount();stage=8;return false;
            }
            if(stage==8){
                if(regularCyborg.hasEffect(MobEffects.RESISTANCE)){
                    require(regularCyborg.getHealth()==75,"actual Resistance V fully blocks the scroll's damage ticks");
                    scrollOwnerPackets=client.wire.packets.size();scrollObserverPackets=other.wire.packets.size();
                }
                if(!regularCyborg.isDeadOrDying()){
                    require(elapsed<=scrollShieldTicks+12,"same native Healing Scroll kills when Wyvern shield expires; hp="
                            +regularCyborg.getHealth()+" effects="+regularCyborg.getActiveEffects());
                    return false;
                }
                require(!regularCyborg.hasEffect(MobEffects.RESISTANCE)&&elapsed>=scrollShieldTicks
                        &&regularCyborg.getKillCredit()==owner,"source Healing Scroll kills the same native boss after protection, with caster credit");
                requireCyborgHurtSound(client,scrollOwnerPackets);requireCyborgHurtSound(other,scrollObserverPackets);
                SkyWars2.LOGGER.info("[check] Healing Scroll hit real 75 HP Exoskeleton; observed shield {} ticks and lethal effect at tick {}",scrollShieldTicks,elapsed);
                collectScrollDrops();restoreShieldRandom();
                game.items().entityUnloaded(regularCyborg);regularCyborg.discard();katana();beginYellow();return false;
            }
            if(stage==1){var candidates=game.items().shishEncounter().snapshot().stream().filter(e->e instanceof net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball&&e.entityTags().contains("piss")).toList();if(candidates.isEmpty()){require(elapsed<10,"actual five-tick Yellow raw inventory emission");return false;}require(candidates.size()==1,"single actual native first Yellow snowball");ball=(net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball)candidates.getFirst();owned.add(ball);authority(ball);require(ball.position().distanceTo(yellowOrigin.add(0,1.75,0))<1e-6&&ball.getDeltaMovement().distanceTo(new Vec3(0,0,.5))<1e-8&&ball.getOwner()==null&&ball.getItem().is(Items.STICK)&&Identifier.parse("lbc:empty").equals(ball.getItem().get(DataComponents.ITEM_MODEL)),"source native ownerless Snowball spawn/motion/invisible item payload");
                owner.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);equipmentUpdate(owner);require(!owner.entityTags().contains("yellow_lightning_active"),"actual unequip clears absent raw passive, no fabricated permanent timer");move(owner,origin.add(-10,0,0));
                victim=new net.minecraft.world.entity.animal.cow.Cow(EntityTypes.COW,level);victim.setPos(yellowOrigin.add(1.2,.75,.5));victim.setNoAi(true);victim.setNoGravity(true);owned.add(victim);level.addFreshEntity(victim);phase=game.server().getTickCount();stage=2;return false;}
            if(stage==2){if(score(victim,"piss")<=0){require(elapsed<5,"actual moving native Snowball trail contact sets shared Psycho counter");return false;}require(score(victim,"piss")<=60&&score(victim,"piss")>=58,"actual Yellow SET60 counter/native shared tick");require(game.items().psycho().effectValue(victim,"piss")>0,"existing shared Psycho engine owns Yellow target effect");game.items().shishEncounter().forget(owner);game.items().psycho().forget(owner);game.items().spellSources().forget(owner);require(game.items().psycho().effectValue(victim,"piss")>0&&game.items().spellSources().source(ball)!=null,"accepted native ball keeps persistent source after author forget");phase=game.server().getTickCount();stage=3;return false;}
            if(stage==3){if(!victim.hasEffect(MobEffects.BLINDNESS)||!victim.hasEffect(MobEffects.SLOWNESS)){require(elapsed<5,"native shared Psycho target blind/slow effect tick");return false;}require(victim.getEffect(MobEffects.BLINDNESS).getAmplifier()==0&&victim.getEffect(MobEffects.SLOWNESS).getAmplifier()==0,"native source Yellow ordinary effect amplifiers");
                if(game.items().wands().electroSnapshot().stream().anyMatch(traces::contains)){require(game.server().getTickCount()-start<340,"actual electrical source lifetimes drain naturally");return false;}return true;}
            throw new IllegalStateException("invalid Shish fixture stage");
        }
        public void close(){if(closed)return;closed=true;try{
            restoreShieldRandom();collectScrollDrops();
            if(stopOwned){game.items().timeStop().end(level);stopOwned=false;}
            if(prepared){owner.stopUsingItem();beta.stopUsingItem();owned.addAll(game.items().shishEncounter().snapshot());for(var actor:owned){if(actor instanceof LivingEntity living){game.items().psycho().clearEffects(living);game.items().indirectKills().clear(living);}game.items().entityUnloaded(actor);actor.discard();}game.items().shishEncounter().stop();game.items().wands().stop();}
            if(level!=null){for(var entry:terrain.entrySet())game.maps().restoreSnapshot(level,entry.getKey(),entry.getValue());for(var entry:terrain.entrySet())require(game.maps().snapshot(level,entry.getKey()).equals(entry.getValue()),"complete native fixture terrain/provenance restoration "+entry.getKey());}
        }finally{try{
            if(saved!=null)saved.restore(game);if(otherSaved!=null)otherSaved.restore(game);if(client!=null)client.ack();if(other!=null)other.ack();if(attribution!=null)attribution.close();for(var entry:globals.entrySet()){var holder=net.minecraft.world.scores.ScoreHolder.forNameOnly(entry.getKey());for(var objective:game.server().getScoreboard().getObjectives())if(entry.getValue().containsKey(objective))game.server().getScoreboard().getOrCreatePlayerScore(holder,objective,true).set(entry.getValue().get(objective));else game.server().getScoreboard().resetSinglePlayerScore(holder,objective);}if(saved!=null)restored(saved);if(otherSaved!=null)restored(otherSaved);
        }finally{if(client!=null)client.close();if(other!=null)other.close();if(level!=null)for(long key:forced)level.setChunkForced((int)key,(int)(key>>32),false);}}}
    }
    private static Fixture running;
    public static void run(GameController game){require(running==null,"exclusive native Shish fixture");running=new Fixture(game);try{running.initialize();}catch(Throwable error){try{running.close();}catch(Throwable cleanup){error.addSuppressed(cleanup);}finally{running=null;}throw error;}}
    public static void start(GameController game){run(game);}
    public static boolean tick(GameController game){if(running==null)return true;try{if(!running.step())return false;running.close();running=null;SkyWars2.LOGGER.info("[check] PASS shish-encounters (actual source egg UseBlock/debit and real source200 crate opening, native Interaction arrow trade, Techno stand conversion, Cyborg retracking and Wyvern cooldown/proximity/motion/sound/cloud, real Healing Scroll respects shield and kills the unprotected Exoskeleton, native75HP MK2 cyborg and HurtTime10 four shared electrical lifetimes, real katana accepted melee/use/motion retention, authored Yellow native inventory/Snowball/contact/shared effects, scoped teardown)");return true;}catch(Throwable error){try{running.close();}catch(Throwable cleanup){error.addSuppressed(cleanup);}finally{running=null;}SkyWars2.LOGGER.error("[check] FAIL shish-encounters",error);return true;}}
    public static void cancel(GameController game){if(running!=null)try{running.close();}finally{running=null;}}
}
