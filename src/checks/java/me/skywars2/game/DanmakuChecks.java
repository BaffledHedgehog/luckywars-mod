package me.skywars2.game;

import me.skywars2.SkyWars2;
import me.skywars2.game.academy.LbcAcademy;
import me.skywars2.game.combat.LbcIndirectKills;
import me.skywars2.game.effects.magic.LbcMana;
import me.skywars2.game.entities.projectiles.LbcDanmaku;
import me.skywars2.game.entities.projectiles.ProjectileSteering;
import me.skywars2.game.items.wands.LbcElectro;
import me.skywars2.game.items.wands.LbcWands;
import me.skywars2.game.players.PlayerStore;
import me.skywars2.game.world.maps.MapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.ScheduledTick;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;
import me.skywars2.game.entities.projectiles.LbcHoming;

/** Real native input/loot and Academy callbacks; successive clicks use actual server ticks. */
public final class DanmakuChecks {
    private DanmakuChecks() { }
    private static Fixture running;
    private static void require(boolean ok,String why){if(!ok)throw new IllegalStateException("Danmaku: "+why);}
    private static int flag(ItemStack stack,String key){return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getIntOr(key,0);}
    private static void flag(ItemStack stack,String key,int value){var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();tag.putInt(key,value);stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));}
    private static Object copy(Object value){if(value instanceof int[] a)return a.clone();if(value instanceof Set<?> s)return new HashSet<>(s);return value;}
    private static Map<Field,Object> fields(Object value){
        var result=new LinkedHashMap<Field,Object>();
        try{for(var f:value.getClass().getFields())if(!Modifier.isStatic(f.getModifiers()))result.put(f,copy(f.get(value)));}
        catch(IllegalAccessException e){throw new IllegalStateException(e);}return result;
    }
    private static void restore(Object value,Map<Field,Object> saved){try{for(var e:saved.entrySet())e.getKey().set(value,copy(e.getValue()));}catch(IllegalAccessException e){throw new IllegalStateException(e);}}
    @SuppressWarnings("unchecked") private static Map<UUID,Long> clickTimes(LbcAcademy academy){try{var f=LbcAcademy.class.getDeclaredField("lastInteractions");f.setAccessible(true);return (Map<UUID,Long>)f.get(academy);}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}}
    private static boolean cleanAttribution(GameController game,ServerPlayer player){
        try{for(var f:LbcIndirectKills.class.getDeclaredFields())if(Map.class.isAssignableFrom(f.getType())){f.setAccessible(true);if(((Map<?,?>)f.get(game.items().indirectKills())).containsKey(player))return false;}}
        catch(IllegalAccessException e){throw new IllegalStateException(e);}return true;
    }
    private static final class Saved {
        final ServerPlayer player;final GameChecks.WandThirdPlayerState state;final PlayerStore.Profile profile;
        final Map<Field,Object> profileFields;final Map<String,Integer> scores=new LinkedHashMap<>();
        final List<Runnable> counters=new ArrayList<>();final boolean shift,sprint,ground;final Long click;
        Saved(GameController game,ServerPlayer player){
            this.player=player;state=new GameChecks.WandThirdPlayerState(player,game.items().mana());profile=game.players().get(player.getUUID());profileFields=fields(profile);
            shift=player.isShiftKeyDown();sprint=player.isSprinting();ground=player.onGround();click=clickTimes(game.items().academy()).get(player.getUUID());
            for(var name:List.of("effect_ghosting","void_resistance","manaregen_visual","danmaku","danmaku_score"))scores.put(name,game.items().mana().score(player,name).get());
            for(var id:BuiltInRegistries.CUSTOM_STAT)stat(Stats.CUSTOM.get(id));
            for(var item:BuiltInRegistries.ITEM)for(var type:List.of(Stats.ITEM_USED,Stats.ITEM_DROPPED,Stats.ITEM_PICKED_UP,Stats.ITEM_CRAFTED))stat(type.get(item));
            for(var type:BuiltInRegistries.ENTITY_TYPE){stat(Stats.ENTITY_KILLED.get(type));stat(Stats.ENTITY_KILLED_BY.get(type));}
            for(var adv:game.server().getAdvancements().getAllAdvancements()){
                var completed=new HashSet<String>();player.getAdvancements().getOrStartProgress(adv).getCompletedCriteria().forEach(completed::add);
                counters.add(()->{for(var key:adv.value().criteria().keySet())if(completed.contains(key))player.getAdvancements().award(adv,key);else player.getAdvancements().revoke(adv,key);});
            }
        }
        <T> void stat(Stat<T> stat){int value=player.getStats().getValue(stat);counters.add(()->player.getStats().setValue(player,stat,value));}
        void restore(GameController game){
            DanmakuChecks.restore(profile,profileFields);state.restore(game);player.setShiftKeyDown(shift);player.setSprinting(sprint);player.setOnGround(ground);
            scores.forEach((key,value)->game.items().mana().score(player,key).set(value));counters.forEach(Runnable::run);
            if(click==null)clickTimes(game.items().academy()).remove(player.getUUID());else clickTimes(game.items().academy()).put(player.getUUID(),click);
            game.items().magic().inventoryChanged(player);
        }
    }
    private static final class Fixture implements AutoCloseable {
        final GameController game;final LbcDanmaku danmaku;final LbcAcademy academy;final LbcMana mana;
        final ServerPlayer owner,other;final Saved saved,otherSaved;final Map<Field,Object> config;
        final Set<Entity> before=Collections.newSetFromMap(new IdentityHashMap<>()),owned=Collections.newSetFromMap(new IdentityHashMap<>());
        final Map<BlockPos,MapManager.BlockSnapshot> blocks=new LinkedHashMap<>();
        final List<ScheduledTick<Block>> blockTicks=new ArrayList<>();final List<ScheduledTick<Fluid>> fluidTicks=new ArrayList<>();
        final BlockPos base;final BoundingBox bounds;final Vec3 at;final int configuredCost;final String epoch;
        final net.minecraft.world.scores.PlayerTeam oldOwnerTeam,oldOtherTeam,team;
        final Map<UUID,Boolean> protectedBystanders=new LinkedHashMap<>();
        Interaction normal,school;ItemStack trial;int phase;long last=Long.MIN_VALUE;boolean closed;
        Fixture(GameController game){
            this.game=game;danmaku=game.items().danmaku();academy=game.items().academy();mana=game.items().mana();epoch=game.items().epoch();
            owner=game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha"));other=game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestBeta"));
            require(game.playing()&&owner!=null&&other!=null&&game.canUseGameplayItems(owner)&&game.canUseGameplayItems(other)&&owner.level()==other.level(),"two active same-dimension participants");
            require(game.server().tickRateManager().runsNormally()&&!game.items().timeStop().stopped(owner.level())&&danmaku.count()==0&&danmaku.remaining(owner)==0&&danmaku.remaining(other)==0&&academy.ownedCount()==0&&academy.pendingCount()==0,"exclusive empty native services and normal clock");
            for(var p:List.of(owner,other))require(p.containerMenu==p.inventoryMenu&&cleanAttribution(game,p)&&!game.items().frost().isFrozen(p)&&game.items().frost().cold(p)==0,"closed menus and no existing frost/combat");
            require(game.server().getScoreboard().getPlayerTeam("danmaku_fixture")==null,"exclusive fixture team");
            saved=new Saved(game,owner);otherSaved=new Saved(game,other);config=fields(game.config());configuredCost=cost();
            oldOwnerTeam=owner.getTeam();oldOtherTeam=other.getTeam();team=game.server().getScoreboard().addPlayerTeam("danmaku_fixture");team.setAllowFriendlyFire(false);
            owner.level().getAllEntities().forEach(before::add);
            base=new BlockPos((owner.blockPosition().getX()>>4)*16+2,240,(owner.blockPosition().getZ()>>4)*16+2);
            bounds=new BoundingBox(base.getX(),base.getY(),base.getZ(),base.getX()+11,base.getY()+18,base.getZ()+13);at=Vec3.atLowerCornerOf(base).add(6,2,6);
        }
        int cost(){return mana.score(net.minecraft.world.scores.ScoreHolder.forNameOnly("danmaku_staff_mana_use"),"lbc.math").get();}
        void initialize(){
            // Other suites may have created Gamma. Retain its body/catalog/roster while isolating
            // these uncapped native nearest-target probes with the existing protected-object predicate.
            for(var player:game.server().getPlayerList().getPlayers())if(player!=owner&&player!=other&&player.level()==owner.level()){
                protectedBystanders.put(player.getUUID(),player.entityTags().contains("strict_map_object"));
                player.entityTags().add("strict_map_object");
                require(!game.items().wands().target(owner,player)&&!game.items().wands().target(other,player),"bystander remains outside both native target searches");
            }
            require(base.getY()+19<owner.level().getMaxY(),"school below native ceiling");
            require(before.stream().noneMatch(e->!(e instanceof ServerPlayer)&&e.position().distanceToSqr(at)<96*96),"96block fixture sphere excludes unrelated entities before uncapped-radius probes");
            for(int x=bounds.minX()>>4;x<=bounds.maxX()>>4;x++)for(int z=bounds.minZ()>>4;z<=bounds.maxZ()>>4;z++){
                var chunk=owner.level().getChunkSource().getChunkNow(x,z);require(chunk!=null&&owner.level().areEntitiesLoaded(net.minecraft.world.level.ChunkPos.pack(x,z)),"resident school columns");
                ((LevelChunkTicks<Block>)chunk.getBlockTicks()).getAll().filter(t->bounds.isInside(t.pos())).forEach(blockTicks::add);
                ((LevelChunkTicks<Fluid>)chunk.getFluidTicks()).getAll().filter(t->bounds.isInside(t.pos())).forEach(fluidTicks::add);
            }
            for(var p:BlockPos.betweenClosed(base,base.offset(11,18,13)))blocks.put(p.immutable(),game.maps().snapshot(owner.level(),p));
            game.config().offhandWands=true;game.config().ranked=false;game.config().lbcSkills=false;
            mana.score(net.minecraft.world.scores.ScoreHolder.forNameOnly("danmaku_staff_mana_use"),"lbc.math").set(1000);
            for(var p:List.of(owner,other)){
                p.getInventory().clearContent();p.inventoryMenu.getCraftSlots().clearContent();p.containerMenu.setCarried(ItemStack.EMPTY);p.getInventory().setSelectedSlot(0);
                p.setGameMode(GameType.SURVIVAL);p.setNoGravity(true);p.setShiftKeyDown(false);p.setSprinting(false);p.setOnGround(false);p.removeAllEffects();p.entityTags().removeAll(Set.of("sin_greed_active","time_stopped"));
                mana.noMagic(p,0);mana.set(p,100000);mana.score(p,"effect_ghosting").set(0);mana.score(p,"danmaku").set(0);mana.score(p,"danmaku_score").set(0);
                var profile=game.players().get(p.getUUID());profile.lbcSkill=0;profile.lbcTrinket=0;Arrays.fill(profile.trinkets,0);Arrays.fill(profile.levelups,0);game.items().magic().inventoryChanged(p);
            }
            move(owner,at);move(other,at.add(0,0,3));game.items().magic().flushCleansing();
            normal=new Interaction(EntityTypes.INTERACTION,owner.level());normal.setPos(at.add(0,0,1));normal.entityTags().add("magic_academy");add(normal);
            var loot=loot("academy_token");var source=Vec3.atLowerCornerOf(base.offset(6,1,6)).add(.25,.25,.75);
            var drop=new ItemEntity(owner.level(),source.x,source.y,source.z,loot);drop.setThrower(owner);drop.setOnGround(true);add(drop);academy.tick();
            require(drop.isRemoved()&&academy.pendingCount()==1,"real grounded token starts Academy placement");
            for(int i=0;i<20&&academy.pendingCount()>0;i++)academy.tick();require(academy.pendingCount()==0,"native school completed");
            for(var e:owner.level().getAllEntities())if(!before.contains(e)&&e!=normal){owned.add(e);if(e instanceof Interaction interaction&&e.entityTags().contains("magic_academy"))school=interaction;}
            require(school!=null&&academy.ownedCount()>0,"real token school Interaction");
            for(var pos:BlockPos.betweenClosed(base.offset(2,11,4),base.offset(10,18,13)))require(owner.level().getBlockState(pos).isAir(),"explicit upper flight fixture requires air at "+pos+" actual="+owner.level().getBlockState(pos));
            presentation();guards();
        }
        void add(Entity e){require(owner.level().addFreshEntity(e),"native fixture entity admission");owned.add(e);}
        void move(ServerPlayer player,Vec3 pos){player.teleportTo(player.level(),pos.x,pos.y,pos.z,Set.of(),0,0,true);player.setDeltaMovement(Vec3.ZERO);}
        ItemStack loot(String leaf){var result=game.lbc().rollTable(owner.level(),at,owner,"lbc:ported/"+leaf);require(result.size()==1&&result.getFirst().getCount()==1,"real singleton loot "+leaf);return result.getFirst();}
        void held(ItemStack stack,InteractionHand hand){owner.stopUsingItem();owner.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);owner.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);owner.setItemInHand(hand,stack);owner.setShiftKeyDown(false);}
        boolean input(InteractionHand hand){return owner.gameMode.useItem(owner,owner.level(),owner.getItemInHand(hand),hand).consumesAction();}
        void presentation(){
            var ordinary=loot("danmaku_staff");var upgraded=loot("academy_danmaku_staff");
            require(ordinary.is(LbcDanmaku.ITEM)&&upgraded.is(LbcDanmaku.ACADEMY)&&LbcDanmaku.isItem(ordinary)&&LbcDanmaku.isAcademy(upgraded)&&!LbcDanmaku.isAcademy(ordinary),"distinct native ordinary and Academy identity");
            require(ordinary.getItem() instanceof eu.pb4.polymer.core.api.item.SimplePolymerItem,"native Polymer carrier");
            for(var key:List.of("transformable","spellwithcooldown","staff","magicwand","danmaku_staff"))require(flag(ordinary,key)==1&&flag(upgraded,key)==1,"source flag "+key);
            require(flag(upgraded,"upgraded")==1&&flag(upgraded,"upgrade_available")==1&&flag(upgraded,"mode")==1,"source Academy additions");
            require(Identifier.parse("lbc:danmaku").equals(ordinary.get(DataComponents.ITEM_MODEL))&&ordinary.get(DataComponents.ITEM_MODEL).equals(upgraded.get(DataComponents.ITEM_MODEL)),"authored staff model");
            require(Identifier.parse("lbc:tier_a").equals(ordinary.get(DataComponents.TOOLTIP_STYLE))&&Identifier.parse("lbc:tier_s").equals(upgraded.get(DataComponents.TOOLTIP_STYLE)),"ordinary A and promoted S tiers");
            var lore=ordinary.get(DataComponents.LORE).lines();var schoolLore=upgraded.get(DataComponents.LORE).lines();
            require(lore.size()==9&&schoolLore.size()==10&&schoolLore.subList(0,9).equals(lore),"nine source lore rows preserved before upgrade marker");
            require(ordinary.get(DataComponents.FOOD)==null&&ordinary.get(DataComponents.CONSUMABLE)==null,"actual staff is the non-edible transformable entry");
            require(ordinary.get(DataComponents.ATTRIBUTE_MODIFIERS).equals(upgraded.get(DataComponents.ATTRIBUTE_MODIFIERS)),"Academy preserves source offhand movement attribute");
            mana.score(owner,"danmaku_score").set(123);
            held(new ItemStack(Items.STONE),InteractionHand.MAIN_HAND);
            require(danmaku.hud(owner).getString().indexOf(0xE134)<0,"accumulated Danmaku score is hidden without its usable wand");
            held(ordinary,InteractionHand.MAIN_HAND);
            require(danmaku.hud(owner).getString().indexOf(0xE134)>=0,"ordinary held wand shows Danmaku points");
            held(upgraded,InteractionHand.OFF_HAND);
            require(danmaku.hud(owner).getString().indexOf(0xE134)>=0,"Academy offhand wand shows Danmaku points");
            mana.score(owner,"danmaku_score").set(0);
        }
        void displayPacket(net.minecraft.world.entity.Display.ItemDisplay display,String model,float scale,boolean card){
            var raw=io.netty.buffer.Unpooled.buffer();
            try{
                var buffer=new net.minecraft.network.RegistryFriendlyByteBuf(raw,owner.registryAccess());
                var packet=new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(display.getId(),display.getEntityData().getNonDefaultValues());
                net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket.STREAM_CODEC.encode(buffer,packet);
                var decoded=net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket.STREAM_CODEC.decode(buffer);
                var received=new net.minecraft.world.entity.Display.ItemDisplay(EntityTypes.ITEM_DISPLAY,owner.level());received.getEntityData().assignValues(decoded.packedItems());
                var getter=net.minecraft.world.entity.Display.class.getDeclaredMethod("createTransformation",net.minecraft.network.syncher.SynchedEntityData.class);getter.setAccessible(true);
                var transform=(com.mojang.math.Transformation)getter.invoke(null,received.getEntityData());
                require(transform.translation().equals(new org.joml.Vector3f())&&transform.scale().distanceSquared(new org.joml.Vector3f(scale))<1e-10f&&transform.rightRotation().equals(new org.joml.Quaternionf()),"wire source translation, signed scale and right rotation");
                var expected=card?new org.joml.Quaternionf(1,0,0,1).normalize():new org.joml.Quaternionf();var left=transform.leftRotation();
                require(Math.abs(left.x()-expected.x())<1e-5&&Math.abs(left.y()-expected.y())<1e-5&&Math.abs(left.z()-expected.z())<1e-5&&Math.abs(left.w()-expected.w())<1e-5,"wire source left rotation");
                require(received.getItemTransform()==(card?net.minecraft.world.item.ItemDisplayContext.FIXED:net.minecraft.world.item.ItemDisplayContext.NONE)&&raw.readableBytes()==0,"native fixed context and complete metadata stream");
                if(card)require(received.getItemStack().is(Items.REPEATING_COMMAND_BLOCK)&&Identifier.parse(model).equals(received.getItemStack().get(DataComponents.ITEM_MODEL)),"authored card carrier and model survive wire");
                else require(received.getItemStack().is(Items.PAPER)&&Identifier.parse(model).equals(received.getItemStack().get(DataComponents.ITEM_MODEL))
                        &&received.getGlowColorOverride()==display.getGlowColorOverride()&&received.getTransformationInterpolationDuration()==1,
                        "sphere model, outline row and tick interpolation survive the display metadata stream");
            }catch(ReflectiveOperationException error){throw new IllegalStateException("Danmaku native display metadata",error);}finally{raw.release();}
        }
        void guards(){
            held(loot("danmaku_staff"),InteractionHand.MAIN_HAND);mana.set(owner,999);
            require(!input(InteractionHand.MAIN_HAND)&&mana.get(owner)==999&&danmaku.count()==0,"strict ordinary1000 admission");
            mana.set(owner,1000);mana.noMagic(owner,5);
            require(input(InteractionHand.MAIN_HAND)&&mana.get(owner)==0,"source nomagic regeneration pause still allows1000 cast");danmaku.forget(owner);mana.noMagic(owner,0);mana.set(owner,1000);
            owner.entityTags().add("time_stopped");try{require(!input(InteractionHand.MAIN_HAND)&&mana.get(owner)==1000&&danmaku.count()==0,"personal Time Stop suppresses new cast");}finally{owner.entityTags().remove("time_stopped");}
            game.items().timeStop().begin(owner.level(),40);try{require(!input(InteractionHand.MAIN_HAND)&&mana.get(owner)==1000&&danmaku.count()==0,"dimension Time Stop suppresses new cast");}finally{game.items().timeStop().end(owner.level());}
            var marker=new Marker(EntityTypes.MARKER,owner.level());marker.setPos(at);marker.entityTags().add("stopper_magic");add(marker);game.items().magic().loaded(marker);
            try{require(!input(InteractionHand.MAIN_HAND)&&mana.get(owner)==1000&&danmaku.count()==0,"real antimagic field suppresses new cast");}finally{game.items().magic().unloaded(marker);marker.discard();game.items().magic().flushCleansing();}
            held(loot("danmaku_staff"),InteractionHand.OFF_HAND);game.config().offhandWands=false;
            try{require(!input(InteractionHand.OFF_HAND)&&mana.get(owner)==1000&&danmaku.count()==0,"offhand configuration prevents native cast");}finally{game.config().offhandWands=true;}
        }
        Cow cow(Vec3 pos){var c=new Cow(EntityTypes.COW,owner.level());c.setPos(pos);c.setNoAi(true);c.setNoGravity(true);add(c);return c;}
        void clear(){danmaku.forget(owner);danmaku.forget(other);}
        LbcDanmaku.Card card(Vec3 pos,Vec3 direction,boolean homing){var card=danmaku.card(owner,pos,direction,homing);owned.add(card.display);return card;}
        void near(double actual,double expected,String why){require(Math.abs(actual-expected)<1e-5,why+" actual="+actual+" expected="+expected);}
        final Set<LbcWands.ElectroTrace> fixtureTraces=Collections.newSetFromMap(new IdentityHashMap<>());
        @SuppressWarnings("unchecked") Set<LbcWands.ElectroTrace> traceStore(){
            try{var field=LbcWands.class.getDeclaredField("electroTraces");field.setAccessible(true);return (Set<LbcWands.ElectroTrace>)field.get(game.items().wands());}
            catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
        }
        void curse(net.minecraft.world.entity.LivingEntity victim){
            var stack=loot("academy_exahoming_wand");flag(stack,"mode",4);held(stack,InteractionHand.MAIN_HAND);owner.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,victim.getEyePosition());
            int cost=mana.score(net.minecraft.world.scores.ScoreHolder.forNameOnly("exahoming_wand_mana_use"),"lbc.math").get();mana.set(owner,cost);
            require(input(InteractionHand.MAIN_HAND)&&mana.get(owner)==0,"native Academy Exahoming mode4 curse input");
            for(int i=0;i<100&&game.items().homing().pendingRayCount()>0;i++)game.items().exasperato().tick();
            require(game.items().homing().pendingRayCount()==0&&game.items().homing().curseSeconds(victim)==60,"actual native curse ray drains and binds intended target");
        }
        void bridges(){
            var homing=game.items().homing();var wands=game.items().wands();require(homing.count()==0&&homing.pendingRayCount()==0&&wands.electroSnapshot().isEmpty(),"exclusive empty Curse and virtual electro services");
            clear();move(owner,at.add(0,11,0));move(other,at.add(0,25,0));var origin=owner.position().add(2,1,0);var victim=cow(owner.position().add(0,0,5));
            try{
                curse(victim);var foreign=danmaku.card(other,origin,new Vec3(1,0,0),false);owned.add(foreign.display);homing.redirect(foreign);
                require(foreign.owner==other&&foreign.direction.dot(victim.getEyePosition().subtract(foreign.display.position()).normalize())>.999,"Curse redirects foreign player's Danmaku card while preserving its original owner");
                homing.clear(victim);victim.discard();clear();
                var board=game.server().getScoreboard();if(other.getTeam()==team)board.removePlayerFromTeam(other.getScoreboardName(),team);
                move(other,owner.position().add(0,0,5));curse(other);var own=danmaku.card(other,origin,new Vec3(1,0,0),false);owned.add(own.display);homing.redirect(own);
                require(own.owner==owner&&own.direction.dot(other.getEyePosition().subtract(own.display.position()).normalize())>.999,"Curse adopts cursed shooter's Danmaku card and redirects toward that victim");
                homing.clear(other);clear();
                var enemy=new LbcWands.ElectroTrace(other,origin,epoch);var friendly=new LbcWands.ElectroTrace(owner,origin,epoch);var outside=new LbcWands.ElectroTrace(other,origin.add(4,0,0),epoch);
                fixtureTraces.addAll(List.of(enemy,friendly,outside));for(var trace:fixtureTraces)wands.higherElectro(trace);
                require(wands.electroSnapshot().containsAll(fixtureTraces)&&wands.clearDanmakuRays(owner,origin,1)==1,"Danmaku clears one enemy nonentity electro trace inside native bomb radius");
                require(!wands.electroSnapshot().contains(enemy)&&wands.electroSnapshot().containsAll(List.of(friendly,outside)),"electro bridge preserves own trace and foreign trace beyond bomb radius");
            }finally{
                homing.clear(victim);homing.clear(other);victim.discard();clear();traceStore().removeAll(fixtureTraces);fixtureTraces.clear();
                game.server().getScoreboard().addPlayerToTeam(other.getScoreboardName(),team);move(owner,at);move(other,at.add(0,20,0));
            }
        }
        void projectiles(){
            clear();held(ItemStack.EMPTY,InteractionHand.MAIN_HAND);move(other,at.add(0,20,0));
            game.server().getScoreboard().addPlayerToTeam(owner.getScoreboardName(),team);game.server().getScoreboard().addPlayerToTeam(other.getScoreboardName(),team);
            var origin=at.add(0,11,0);var shot=card(origin,new Vec3(0,0,1),false);
            require(shot.owner==owner&&!shot.homing&&danmaku.owner(shot.display)==owner&&danmaku.managed(shot.display),"managed card owner and direct source kind");
            displayPacket(shot.display,"lbc:card_1",.5f,true);danmaku.tick();near(shot.display.position().distanceTo(origin),1.2,"three native0.4 substeps per tick removed="+shot.display.isRemoved()+" age="+shot.age+" ownerValid="+game.canUseGameplayItems(owner)+" fromBlock="+owner.level().getBlockState(BlockPos.containing(origin))+" currentBlock="+owner.level().getBlockState(shot.display.blockPosition()));require(shot.age==1,"one source lifetime increment per tick");
            var paused=shot.display.position();int age=shot.age;game.items().timeStop().begin(owner.level(),40);
            try{danmaku.tick();require(shot.age==age&&shot.display.position().equals(paused),"Time Stop freezes card motion and age");}finally{game.items().timeStop().end(owner.level());}
            clear();shot=card(origin,new Vec3(0,0,1),true);displayPacket(shot.display,"lbc:card_2",.5f,true);clear();
            var shield=new ItemStack(LbcElectro.SHIELD);
            move(other,origin.add(0,-1,3));other.setItemInHand(InteractionHand.MAIN_HAND,shield);
            shot=card(origin,new Vec3(0,0,1),false);
            try {
                require(other.gameMode.useItem(other,other.level(),shield,InteractionHand.MAIN_HAND).consumesAction()
                        &&other.isUsingItem(),"native electric shield use begins");
                game.items().electro().tick();
                require(shot.owner==other&&shot.direction.distanceToSqr(new Vec3(0,0,-1))<1e-10,"electric shield changes authoritative direction and owner of a Danmaku card");
                danmaku.tick();
                near(shot.display.getZ(),origin.z-1.2,"reflected direction changes the actual stepped trajectory");
            } finally {other.stopUsingItem();other.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);move(other,at.add(0,20,0));clear();}
            shot=card(origin,new Vec3(0,0,1),false);shot.age=59;danmaku.tick();require(shot.display.isRemoved()&&danmaku.cards().isEmpty(),"native card lifetime60 retires display");
            var wall=base.offset(6,14,7);owner.level().setBlock(wall.below(),net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(),3);owner.level().setBlock(wall,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(),3);
            shot=card(Vec3.atLowerCornerOf(wall).add(.2,.2,-.3),new Vec3(0,0,1),false);danmaku.tick();require(shot.display.isRemoved(),"solid block intercepts three-substep ray");
            owner.level().setBlock(wall,net.minecraft.world.level.block.Blocks.SHORT_GRASS.defaultBlockState(),3);
            shot=card(Vec3.atLowerCornerOf(wall).add(.2,.2,-.3),new Vec3(0,0,1),false);danmaku.tick();require(shot.display.isRemoved(),"non-air replaceable grass still intercepts source card");
            owner.level().setBlock(wall,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),3);owner.level().setBlock(wall.below(),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),3);clear();
            var target=cow(origin.add(0,0,2));game.server().getScoreboard().addPlayerToTeam(target.getScoreboardName(),team);mana.score(owner,"danmaku_score").set(0);
            shot=card(target.position().add(-.3,.3,-.5),new Vec3(0,0,1),false);float health=target.getHealth();var movement=target.getDeltaMovement();danmaku.tick();near(health-target.getHealth(),.325,"card receives the author's half-damage balance change");
            require(shot.display.isRemoved()&&mana.score(owner,"danmaku_score").get()==3,"single accepted collision consumes card and scores3");
            require(target.getDeltaMovement().equals(movement),"attackerless source card preserves motion without an added knockback impulse");
            require(target.damageCooldownTime>10&&target.getLastDamageSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_COOLDOWN),"first native card establishes a real hurt cooldown and uses imported generic cooldown bypass");
            health=target.getHealth();shot=card(target.position().add(-.3,.3,-.5),new Vec3(0,0,1),false);danmaku.tick();near(health-target.getHealth(),.325,"imported generic damage tag bypasses native hurt invulnerability");require(mana.score(owner,"danmaku_score").get()==6,"each accepted generic hit adds source score3 despite existing hurt cooldown");
            target.setHealth(.25f);var existing=Collections.newSetFromMap(new IdentityHashMap<Entity,Boolean>());owner.level().getAllEntities().forEach(existing::add);
            card(target.position().add(-.3,.3,-.5),new Vec3(0,0,1),false);danmaku.tick();
            for(var e:owner.level().getAllEntities())if(!existing.contains(e))owned.add(e);
            require(target.isDeadOrDying()&&target.getKillCredit()==owner,"lethal attackerless card inherits its caster's actual native kill credit");
            target.discard();clear();
            for(var tag:List.of("strict_map_object","sin_greed_active")){
                var protectedMob=cow(origin.add(0,0,2));protectedMob.entityTags().add(tag);health=protectedMob.getHealth();card(protectedMob.position().add(-.3,.3,-.5),new Vec3(0,0,1),false);danmaku.tick();near(protectedMob.getHealth(),health,"protected native mob "+tag);protectedMob.discard();clear();
            }
            move(other,origin.add(0,0,2));health=other.getHealth();card(other.position().add(-.3,.3,-.5),new Vec3(0,0,1),false);danmaku.tick();near(other.getHealth(),health,"allied player protected from direct source card");clear();move(other,at.add(0,20,0));
            var friend=cow(origin.add(2,0,3));game.server().getScoreboard().addPlayerToTeam(friend.getScoreboardName(),team);var enemy=cow(origin.add(-3,0,6));
            shot=card(origin,new Vec3(0,0,1),true);danmaku.tick();require(shot.direction.x<0,"homing chooses enemy rather than closer allied mob");friend.discard();enemy.discard();clear();
            shot=card(origin,new Vec3(0,0,1),false);var display=shot.display;danmaku.unloaded(display);require(danmaku.cards().isEmpty()&&display.isRemoved(),"native unload retires owned card");
            shot=card(origin,new Vec3(0,0,1),false);display=shot.display;danmaku.forget(owner);require(danmaku.cards().isEmpty()&&display.isRemoved(),"owner retirement clears own card");
        }
        void playerOnlyHoming() {
            var level = owner.level();
            var board = game.server().getScoreboard();
            var players = List.of(owner, other);
            var oldMana = List.of(mana.get(owner), mana.get(other));
            var mobs = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE,
                    Identifier.parse("minecraft:mobs"));
            move(owner, at.add(-2, 11, 3));
            move(other, at.add(2, 11, 3));

            var unexpected = new ArrayList<LivingEntity>();
            for (var entity : level.getAllEntities()) {
                if (entity instanceof LivingEntity living && entity != owner && entity != other
                        && entity.getType().builtInRegistryHolder().is(mobs)
                        && players.stream().anyMatch(player -> game.items().wands().target(player, entity))) {
                    unexpected.add(living);
                }
            }
            require(unexpected.isEmpty(), "player-only homing starts before any eligible mob is published "+unexpected);
            for (var player : players) {
                require(game.allowDamage(player) && level.getEntity(player.getUUID()) == player
                        && level.players().contains(player) && game.items().lifetimes().loadedTargets().contains(player),
                        "each real match participant is present in both native and cached target catalogs "+player.getScoreboardName());
            }

            try {
                for (boolean upgraded : new boolean[] {false, true}) {
                    for (var player : players) {
                        board.addPlayerToTeam(player.getScoreboardName(), team);
                        player.setShiftKeyDown(false);
                        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                        player.setItemInHand(InteractionHand.MAIN_HAND, loot(upgraded ? "academy_danmaku_staff" : "danmaku_staff"));
                        mana.set(player, cost());
                        require(player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND)
                                        .consumesAction() && danmaku.remaining(player) == 20 && mana.get(player) == 0,
                                "both actual Gohei holders use the native paid main-hand route");
                    }

                    danmaku.tick();
                    var batch = danmaku.cards();
                    var homing = batch.stream().filter(card -> card.homing).toList();
                    for (var player : players) {
                        var origin = player.getEyePosition().add(0, -.5, 0);
                        require(homing.stream().filter(card -> card.owner == player && card.age == 1
                                        && card.display.position().distanceToSqr(origin) < 1e-14).count() == (upgraded ? 8 : 4),
                                "with no eligible target, only the authored homing cards wait for a target");
                        if (!upgraded) {
                            require(batch.stream().filter(card -> card.owner == player && !card.homing
                                            && card.display.position().distanceToSqr(origin) > 1).count() == 5,
                                    "ordinary straight cards move independently beside waiting homing cards");
                        }
                    }

                    board.removePlayerFromTeam(owner.getScoreboardName(), team);
                    board.removePlayerFromTeam(other.getScoreboardName(), team);
                    if (oldOwnerTeam != null) board.addPlayerToTeam(owner.getScoreboardName(), oldOwnerTeam);
                    if (oldOtherTeam != null) board.addPlayerToTeam(other.getScoreboardName(), oldOtherTeam);
                    require(!owner.isAlliedTo(other) && game.items().wands().target(owner, other)
                            && game.items().wands().target(other, owner), "native FFA teams allow both eligible opposing holders");

                    var positions = new IdentityHashMap<LbcDanmaku.Card, Vec3>();
                    var directions = new IdentityHashMap<LbcDanmaku.Card, Vec3>();
                    for (var card : homing) {
                        var opponent = card.owner == owner ? other : owner;
                        var end = card.display.position();
                        var aim = card.direction;
                        for (int i = 0; i < 3; i++) {
                            aim = ProjectileSteering.turn(aim, opponent.getEyePosition().subtract(end), Math.atan(.06));
                            end = end.add(aim.scale(.4));
                        }
                        positions.put(card, end);
                        directions.put(card, aim);
                    }
                    danmaku.tick();
                    for (var card : homing) {
                        require(card.age == 2 && !card.display.isRemoved()
                                        && card.display.position().distanceToSqr(positions.get(card)) < 1e-14
                                        && card.direction.distanceToSqr(directions.get(card)) < 1e-14,
                                "same native homing card resumes toward the only opposing Gohei holder upgraded="+upgraded
                                        +" actual="+card.display.position()+" expected="+positions.get(card));
                    }
                    clear();
                }
            } finally {
                clear();
                for (int i = 0; i < players.size(); i++) {
                    var player = players.get(i);
                    mana.set(player, oldMana.get(i));
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                }
                move(owner, at);
                move(other, at.add(0, 20, 0));
            }
        }

        void homingOpponent() {
            var level = owner.level();
            var board = game.server().getScoreboard();
            var origin = at.add(.5, 11.5, .5);
            var initial = new Vec3(0, 0, 1);
            var wall = BlockPos.containing(origin).offset(0, 0, 2);
            var far = cow(origin.add(6, 34, 2));
            var stand = new ArmorStand(EntityTypes.ARMOR_STAND, level);
            stand.setPos(origin.add(2, 0, 2));
            stand.setNoGravity(true);
            add(stand);
            board.removePlayerFromTeam(owner.getScoreboardName(), team);
            board.removePlayerFromTeam(other.getScoreboardName(), team);
            if (oldOwnerTeam != null) board.addPlayerToTeam(owner.getScoreboardName(), oldOwnerTeam);
            if (oldOtherTeam != null) board.addPlayerToTeam(other.getScoreboardName(), oldOtherTeam);
            try {
                move(other, origin.add(-3, 0, 4));
                require(game.allowDamage(other) && !owner.isAlliedTo(other)
                        && game.items().wands().target(owner, other), "connected hostile player retains actual match admission and team");
                var mobs = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE,
                        Identifier.parse("minecraft:mobs"));
                require(!stand.getType().builtInRegistryHolder().is(mobs) && other.getType().builtInRegistryHolder().is(mobs)
                        && far.getType().builtInRegistryHolder().is(mobs), "native authored homing selector distinguishes player and stand");
                var indexed = game.items().lifetimes().loadedTargets();
                require(indexed.contains(other) && indexed.contains(stand) && indexed.contains(far),
                        "native index sees the connected opponent, excluded stand and distant eligible mob");
                require(stand.distanceToSqr(origin) < other.distanceToSqr(origin)
                        && other.distanceToSqr(origin) < far.distanceToSqr(origin), "deterministic projectile-relative ordering");

                requireHomingTrajectory(origin, initial, other,
                        "homing ignores untagged closer armour stand and pursues the nearest eligible player instead of a distant mob");
                clear();

                var nearMob = cow(origin.add(3, 0, 1));
                try {
                    requireHomingTrajectory(origin, initial, nearMob,
                            "a genuinely closer eligible mob still wins over the opposing player");
                } finally {
                    nearMob.discard();
                    clear();
                }

                for (int x = -1; x <= 1; x++)
                    level.setBlock(wall.offset(x, 0, 0), Blocks.STONE.defaultBlockState(), 818);
                var shot = requireHomingTrajectory(origin, initial, other,
                        "source aim can see a valid opponent behind a wall until solid terrain stops the card");
                danmaku.tick();
                require(shot.display.isRemoved(), "steered homing card cannot travel through the solid wall");
                clear();
            } finally {
                for (int x = -1; x <= 1; x++)
                    level.setBlock(wall.offset(x, 0, 0), Blocks.AIR.defaultBlockState(), 818);
                board.addPlayerToTeam(owner.getScoreboardName(), team);
                board.addPlayerToTeam(other.getScoreboardName(), team);
                move(other, at.add(0, 20, 0));
                far.discard();
                stand.discard();
                clear();
            }
        }

        LbcDanmaku.Card requireHomingTrajectory(Vec3 origin, Vec3 initial, LivingEntity target, String message) {
            var end = origin;
            var aim = initial;
            for (int i = 0; i < 3; i++) {
                aim = ProjectileSteering.turn(aim, target.getEyePosition().subtract(end), Math.atan(.06));
                end = end.add(aim.scale(.4));
            }
            var shot = card(origin, initial, true);
            danmaku.tick();
            require(shot.age == 1 && shot.display.position().distanceToSqr(end) < 1e-14
                    && shot.direction.distanceToSqr(aim) < 1e-14,
                    message+" pos="+shot.display.position()+" expected="+end);
            return shot;
        }

        /** Exercise a tie that breaks after the first substep, then a dense search with a distant winner. */
        void homingSearch() {
            var origin = at.add(0, 11, 0);
            var left = cow(origin.add(-3, 0, 6));
            var right = cow(origin.add(3, 0, 6));
            LivingEntity first = null;
            for (var entity : owner.level().getAllEntities()) {
                if (entity == left || entity == right) {
                    first = (LivingEntity)entity;
                    break;
                }
            }
            require(first != null, "native tied targets were published");
            var second = first == left ? right : left;
            var initial = new Vec3(first == left ? .15 : -.15, 0, 1).normalize();
            var aim = ProjectileSteering.turn(initial, first.getEyePosition().subtract(origin), Math.atan(.06));
            var end = origin.add(aim.scale(.4));
            require(second.distanceToSqr(end) < first.distanceToSqr(end), "first substep crosses target bisector");
            for (int i = 0; i < 2; i++) {
                aim = ProjectileSteering.turn(aim, second.getEyePosition().subtract(end), Math.atan(.06));
                end = end.add(aim.scale(.4));
            }
            var tied = card(origin, initial, true);
            danmaku.tick();
            require(tied.age == 1 && tied.display.position().distanceToSqr(end) < 1e-14
                    && tied.direction.distanceToSqr(aim) < 1e-14,
                    "homing retains native order at an exact tie and reselects at the bisector");
            clear();
            left.discard();
            right.discard();

            var distant = cow(origin.add(-4, 40, 2));
            var decoys = new ArrayList<Cow>();
            for (int i = 0; i < 64; i++) {
                decoys.add(cow(origin.add(i % 9 - 4, 52 + i % 5, i / 9 - 3)));
            }
            var protectedMob = cow(origin.add(3, 2, 4));
            protectedMob.entityTags().add("strict_map_object");
            end = origin;
            aim = new Vec3(0, 0, 1);
            for (int i = 0; i < 3; i++) {
                aim = ProjectileSteering.turn(aim, distant.getEyePosition().subtract(end), Math.atan(.06));
                end = end.add(aim.scale(.4));
            }
            var cards = new ArrayList<LbcDanmaku.Card>();
            for (int i = 0; i < 72; i++) cards.add(card(origin, new Vec3(0, 0, 1), true));
            danmaku.tick();
            for (var shot : cards) {
                require(shot.age == 1 && shot.display.position().distanceToSqr(end) < 1e-14
                        && shot.direction.distanceToSqr(aim) < 1e-14,
                        "dense homing keeps the exact three-step trajectory to an eligible target beyond 32 blocks");
            }
            distant.discard();
            danmaku.tick();
            require(cards.stream().allMatch(shot -> shot.age == 2 && shot.display.position().y > origin.y),
                    "removing the target reselects from the next tick's live recipients");
            clear();
            protectedMob.discard();
            decoys.forEach(Entity::discard);
        }

        void bombs(){
            clear();held(loot("danmaku_staff"),InteractionHand.MAIN_HAND);owner.setShiftKeyDown(true);mana.set(owner,0);mana.score(owner,"danmaku_score").set(49);
            require(!input(InteractionHand.MAIN_HAND)&&mana.get(owner)==0&&mana.score(owner,"danmaku_score").get()==49&&danmaku.bombs().isEmpty(),"free bomb still requires charge50");
            mana.score(owner,"danmaku_score").set(50);require(input(InteractionHand.MAIN_HAND)&&mana.get(owner)==0&&mana.score(owner,"danmaku_score").get()==0&&danmaku.bombs().size()==1,"zero-mana bomb captures all50 charge and consumes no mana");
            var bomb=danmaku.bombs().getFirst();owned.add(bomb.display);
            require(bomb.owner==owner&&bomb.charge==50&&bomb.display.getGlowColorOverride()==LbcDanmaku.SPELLCARD_GLOW,
                "stable bomb owner, captured source charge and red palette");
            displayPacket(bomb.display,"lbc:hakurei_sphere",0,false);
            danmaku.tick();require(bomb.age==4&&bomb.radius()==0,"bomb advances four source age units and integer radius");
            displayPacket(bomb.display,"lbc:hakurei_sphere",.24f,false);
            var fixed=bomb.display.position();move(owner,at.add(3,0,0));danmaku.tick();
            require(bomb.display.position().equals(fixed),"bomb stays at cast position as owner moves");
            var center=bomb.display.position();
            var victim=cow(center);
            var armored=cow(center.add(.5,0,0));
            armored.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR).setBaseValue(40);
            var outside=cow(center.add(1.8,1.8,0));
            var role=cow(center.add(.1,0,0));role.entityTags().add("strict_map_object");
            var greed=cow(center.add(-.1,0,0));greed.entityTags().add("sin_greed_active");
            move(other,center);
            float allyHealth=other.getHealth(),victimHealth=victim.getHealth(),roleHealth=role.getHealth(),greedHealth=greed.getHealth();
            float armoredHealth=armored.getHealth(),outsideHealth=outside.getHealth();
            Vec3 motion=new Vec3(.125,.2,-.25);
            victim.setDeltaMovement(motion);victim.hurtTime=7;victim.setInvulnerableTime(18);
            var hostile=new net.minecraft.world.entity.projectile.arrow.Arrow(EntityTypes.ARROW,owner.level());hostile.setOwner(victim);hostile.setPos(center);add(hostile);
            var friendly=new net.minecraft.world.entity.projectile.arrow.Arrow(EntityTypes.ARROW,owner.level());friendly.setOwner(owner);friendly.setPos(center);add(friendly);
            for(int i=0;i<7;i++)danmaku.tick();
            require(bomb.age==36&&bomb.pulseTicks==9,"normal bomb reaches nine active ticks");
            near(victim.getHealth(),victimHealth,"no HP pulse through active tick nine");
            danmaku.tick();
            require(bomb.age==40&&bomb.pulseTicks==0&&bomb.radius()==2,"normal bomb emits its first scheduled radius-two pulse");
            displayPacket(bomb.display,"lbc:hakurei_sphere",2.4f,false);
            near(victim.getHealth(),victimHealth-.5,"normal bomb removes its balance-adjusted half HP on tick ten");
            double debit=.1/(1+.1*Math.log(40.0/30));
            near(armored.getHealth(),armoredHealth-debit,"40 armor applies the tapered excess once after native mitigation");
            near(outside.getHealth(),outsideHealth,"cube corner outside the real sphere takes no damage");
            require(victim.getLastHurtByMob()==owner,"direct bomb damage retains actual caster credit");
            require(victim.hurtTime==7&&victim.getInvulnerableTime()==18&&victim.getDeltaMovement().equals(motion),
                "HP pulse preserves hurt response, debounce and momentum");
            near(role.getHealth(),roleHealth,"bomb protects technical mob");near(greed.getHealth(),greedHealth,"bomb protects active Greed");near(other.getHealth(),allyHealth,"bomb protects allied player");
            require(hostile.isRemoved()&&!friendly.isRemoved(),"bomb clears a hostile projectile before the independent HP pulse");
            require(!victim.entityTags().contains("nodmg")&&!victim.entityTags().contains("nodmg1"),"bomb does not leak legacy global no-damage tags to mobs");
            victim.discard();armored.discard();outside.discard();role.discard();greed.discard();friendly.discard();move(other,at.add(0,20,0));
            int age=bomb.age;game.items().timeStop().begin(owner.level(),40);try{danmaku.tick();require(bomb.age==age,"Time Stop freezes bomb captured lifetime");}finally{game.items().timeStop().end(owner.level());}
            bomb.age=48;danmaku.tick();require(bomb.display.isRemoved()&&danmaku.bombs().isEmpty(),"bomb expires only once age exceeds captured charge");clear();move(owner,at);
            mana.score(owner,"danmaku_score").set(1500);
            require(input(InteractionHand.MAIN_HAND),"large source bomb is uncapped");
            bomb=danmaku.bombs().getFirst();owned.add(bomb.display);
            bomb.age=996;danmaku.tick();
            require(bomb.age==1000&&bomb.radius()==60,"large bomb nested floor radius at source age1000");
            var repeated=cow(bomb.display.position());float repeatedHealth=repeated.getHealth();
            for(int i=0;i<9;i++)danmaku.tick();
            near(repeated.getHealth(),repeatedHealth-.5,"first direct pulse");
            for(int i=0;i<9;i++)danmaku.tick();
            near(repeated.getHealth(),repeatedHealth-.5,"full half-second pause between pulses");
            danmaku.tick();
            near(repeated.getHealth(),repeatedHealth-1,"second direct pulse after exactly ten more active ticks");
            repeated.discard();
            clear();
            held(game.lbc().rollTable(owner.level(),owner.position(),owner,"lbc:bomb_item").getFirst(),InteractionHand.MAIN_HAND);
            require(input(InteractionHand.MAIN_HAND)&&owner.getMainHandItem().isEmpty(),"actual Hakurei bomb consumes one collectible");
            var fast=danmaku.bombs().getFirst();
            require(fast.fast&&fast.owner==owner&&fast.display.getGlowColorOverride()==LbcDanmaku.HAKUREI_BOMB_GLOW,
                "consumable publishes the fast bomb with the yellow palette");
            var fastVictim=cow(fast.display.position());
            var immune=cow(fast.display.position());
            immune.setPermanentlyInvulnerable(true);
            float fastHealth=fastVictim.getHealth(),immuneHealth=immune.getHealth();
            for(int i=0;i<9;i++)danmaku.tick();
            near(fastVictim.getHealth(),fastHealth,"fast growth does not shorten the ten-tick pulse interval");
            danmaku.tick();
            near(fastVictim.getHealth(),fastHealth-1,"Hakurei bomb keeps its independent damage amount");
            near(immune.getHealth(),immuneHealth,"direct HP pulse respects permanent invulnerability");
            fastVictim.discard();immune.discard();clear();
            for (int i=0;i<=LbcDanmaku.SPHERE_SLOTS;i++) require(danmaku.useTouhouBomb(owner),"concurrent native bomb "+i);
            var spheres=danmaku.bombs();
            for (int i=0;i<LbcDanmaku.SPHERE_SLOTS;i++) require(spheres.get(i).sphereSlot()==i,"distinct outline row "+i);
            require(spheres.getLast().sphereSlot()==-1,"extra gameplay bomb waits for an available outline row");
            danmaku.unloaded(spheres.getFirst().display);
            require(spheres.getLast().sphereSlot()==0,"waiting bomb inherits the released outline row");
            clear();
        }
        final Set<UUID> emitted=new HashSet<>();int pattern=-1;boolean patternStarted,geometry;int elapsed,homingEmitted;
        void startPattern(){
            clear();emitted.clear();elapsed=0;homingEmitted=0;geometry=false;patternStarted=true;move(owner,at.add(0,11,0));move(other,at.add(0,24,0));owner.setYRot(0);owner.setXRot(0);
            // Actual volley ticks run at zero mana. Pause unrelated regeneration
            // and its empty-mana Crux drop; this state does not block staff input.
            mana.noMagic(owner,100000);
            var hand=pattern%2==0?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;boolean upgraded=pattern==2||pattern==3||pattern==5;
            held(loot(upgraded?"academy_danmaku_staff":"danmaku_staff"),hand);if(pattern>=4){hand=InteractionHand.MAIN_HAND;held(loot(upgraded?"academy_danmaku_staff":"danmaku_staff"),hand);owner.setItemInHand(InteractionHand.OFF_HAND,loot(upgraded?"academy_danmaku_staff":"danmaku_staff"));}mana.set(owner,pattern>=4?2000:1000);require(input(hand)&&mana.get(owner)==0&&danmaku.remaining(owner)==(pattern>=4?40:20),"actual native hand input queues20 per paid staff "+pattern);
        }
        boolean patternTick(){
            var fresh=new ArrayList<LbcDanmaku.Card>();for(var c:danmaku.cards()){if(emitted.add(c.display.getUUID())){fresh.add(c);if(c.homing)homingEmitted++;}owned.add(c.display);}if(!geometry&&!fresh.isEmpty()&&pattern<4){firstGeometry(fresh);geometry=true;}
            if(danmaku.remaining(owner)>0){require(++elapsed<=(pattern>=4?43:23),"bounded actual-tick source volley");return false;}
            int expected=switch(pattern){case 0->40;case 1->35;case 2->89;case 3->60;case 4->150;default->298;};int homing=switch(pattern){case 0->8;case 1->12;case 2->72;case 3->0;case 4->40;default->144;};require(homingEmitted==homing,"full source homing/straight composition "+pattern+" actual="+homingEmitted);require(emitted.size()==expected,"full authored20tick volley "+pattern+" emitted="+emitted.size()+" expected="+expected);clear();patternStarted=false;return true;
        }
        void firstGeometry(List<LbcDanmaku.Card> batch){
            if(pattern==0){
                var direct=batch.stream().filter(c->!c.homing).toList();require(batch.size()==9&&direct.size()==5,"source main phase1 emits five straight and four homing");
                for(int yaw:new int[]{30,15,0,-15,-30})require(direct.stream().anyMatch(c->c.direction.distanceToSqr(Vec3.directionFromRotation(0,yaw))<1e-10),"source main phase1 authored yaw "+yaw);
            }else if(pattern==1){
                require(batch.size()==2&&batch.stream().noneMatch(c->c.homing),"source offhand phase1 two straight cards");
                for(double x:new double[]{-.3,.3})require(batch.stream().anyMatch(c->Math.abs(c.display.getX()-owner.getX()-x)<1e-5&&Math.abs(c.display.getY()-(owner.getEyeY()-.5))<1e-5),"source ordinary offhand local offset "+x);
            }else if(pattern==2)require(batch.size()==8&&batch.stream().allMatch(c->c.homing),"source Academy main phase1 eight homing cards");
            else{
                require(batch.size()==6&&batch.stream().noneMatch(c->c.homing),"source Academy offhand six-card ring");
                double[][] offsets={{0,.547723},{.474342,.273861},{.474342,-.273861},{0,-.547723},{-.474342,-.273861},{-.474342,.273861}};
                for(var offset:offsets)require(batch.stream().anyMatch(c->Math.abs(c.display.getX()-owner.getX()-offset[0])<1e-5&&Math.abs(c.display.getY()-owner.getEyeY()-offset[1])<1e-5),"source Academy offhand authored ring geometry "+Arrays.toString(offset));
            }
        }
        void counters(){
            clear();var main=loot("danmaku_staff");var off=loot("danmaku_staff");held(main,InteractionHand.MAIN_HAND);owner.setItemInHand(InteractionHand.OFF_HAND,off);mana.set(owner,2000);
            require(input(InteractionHand.MAIN_HAND)&&mana.get(owner)==0&&danmaku.remaining(owner)==40,"native dual-hand input spends2000 and adds40 shared ticks");clear();
            held(main,InteractionHand.MAIN_HAND);mana.set(owner,2000);require(input(InteractionHand.MAIN_HAND)&&input(InteractionHand.MAIN_HAND)&&danmaku.remaining(owner)==40&&mana.get(owner)==0,"successive paid casts add shared duration");
            held(ItemStack.EMPTY,InteractionHand.MAIN_HAND);danmaku.tick();require(danmaku.remaining(owner)==39&&danmaku.cards().isEmpty(),"put-away staff counter decays without inventory fallback shots");
            owner.setItemInHand(InteractionHand.MAIN_HAND,main);danmaku.tick();danmaku.tick();require(!danmaku.cards().isEmpty(),"returning held staff resumes surviving shared timer");clear();
            held(main,InteractionHand.MAIN_HAND);mana.set(owner,1000);require(input(InteractionHand.MAIN_HAND),"counter pause real native input");int ticks=danmaku.remaining(owner);
            game.items().timeStop().begin(owner.level(),40);try{danmaku.tick();require(danmaku.remaining(owner)==ticks&&danmaku.cards().isEmpty(),"dimension Time Stop freezes pending shared volley");}finally{game.items().timeStop().end(owner.level());}
            var marker=new Marker(EntityTypes.MARKER,owner.level());marker.setPos(owner.position());marker.entityTags().add("stopper_magic");add(marker);game.items().magic().loaded(marker);
            try{danmaku.tick();require(danmaku.remaining(owner)==ticks&&danmaku.cards().isEmpty(),"real antimagic pauses pending shared volley rather than spending timer");}finally{game.items().magic().unloaded(marker);marker.discard();game.items().magic().flushCleansing();}
            danmaku.tick();require(danmaku.remaining(owner)==ticks-1&&!danmaku.cards().isEmpty(),"pending volley resumes after real antimagic leaves");clear();

        }
        void trials(){
            for(var hand:InteractionHand.values())for(boolean legacy:new boolean[]{false,true})for(int charge:new int[]{1499,1500}){
                var used=trial.copy();if(legacy)used=used.transmuteCopy(Items.CARROT_ON_A_STICK);held(used,hand);owner.setShiftKeyDown(true);mana.set(owner,0);mana.score(owner,"danmaku_score").set(charge);
                require(legacy?game.items().wands().use(owner,hand):input(hand),"free actual used trial bomb "+hand+"/"+legacy+"/"+charge);
                require(flag(used,"upgrade_available")== (charge==1500?1:0)&&flag(used,"upgraded")==0,"inclusive1500 readiness only on ordinary used stack");clear();
            }
            held(trial,InteractionHand.MAIN_HAND);var otherTrial=trial.copy();owner.setItemInHand(InteractionHand.OFF_HAND,otherTrial);owner.setShiftKeyDown(true);mana.score(owner,"danmaku_score").set(1500);
            require(input(InteractionHand.OFF_HAND)&&flag(otherTrial,"upgrade_available")==1&&flag(trial,"upgrade_available")==0,"offhand trial does not ready unused ordinary mainhand");clear();
            held(trial,InteractionHand.MAIN_HAND);owner.setShiftKeyDown(true);mana.score(owner,"danmaku_score").set(1500);require(input(InteractionHand.MAIN_HAND)&&flag(trial,"upgrade_available")==1,"actual Academy-assigned trial readies at inclusive1500");clear();owner.setShiftKeyDown(false);
        }
        boolean step(){
            require(game.playing()&&game.items().currentEpoch(epoch),"active fixture match and epoch");long now=owner.level().getGameTime();if(now==last)return false;last=now;
            if(phase==0){playerOnlyHoming();projectiles();homingOpponent();homingSearch();bridges();bombs();counters();phase=1;pattern=0;startPattern();return false;}
            if(phase==1){if(!patternTick())return false;if(++pattern<6){startPattern();return false;}phase=2;move(owner,at);held(loot("danmaku_staff"),InteractionHand.MAIN_HAND);trial=owner.getMainHandItem();require(academy.interact(owner,InteractionHand.MAIN_HAND,normal)&&LbcAcademy.trial(trial),"real Academy assigns ordinary Danmaku trial");return false;}
            if(phase==2){trials();phase=3;return false;}
            require(phase==3&&academy.interact(owner,InteractionHand.MAIN_HAND,school),"native token-school promotion callback");var stack=owner.getMainHandItem();var expected=loot("academy_danmaku_staff");
            require(stack.is(LbcDanmaku.ACADEMY)&&flag(stack,"upgraded")==1&&Identifier.parse("lbc:tier_s").equals(stack.get(DataComponents.TOOLTIP_STYLE)),"native Academy promotion produces source S tier");
            require(stack.get(DataComponents.LORE).lines().equals(expected.get(DataComponents.LORE).lines())&&stack.get(DataComponents.ITEM_MODEL).equals(expected.get(DataComponents.ITEM_MODEL))&&school.isRemoved(),"source promotion presentation equals real loot and consumes token-school");return true;
        }
        @Override public void close(){
            if(closed)return;closed=true;try{traceStore().removeAll(fixtureTraces);fixtureTraces.clear();owner.stopUsingItem();game.items().timeStop().end(owner.level());danmaku.forget(owner);danmaku.forget(other);academy.stop();
            for(var e:owned){if(e instanceof net.minecraft.world.entity.LivingEntity living)game.items().indirectKills().clear(living);e.discard();}
            for(var p:List.of(owner,other))game.items().indirectKills().clear(p);
            owner.level().getBlockTicks().clearArea(bounds);owner.level().getFluidTicks().clearArea(bounds);
            for(var e:blocks.entrySet()){if(owner.level().getBlockEntity(e.getKey()) instanceof net.minecraft.world.Container container)container.clearContent();game.maps().restoreSnapshot(owner.level(),e.getKey(),e.getValue());}
            owner.level().getBlockTicks().clearArea(bounds);owner.level().getFluidTicks().clearArea(bounds);blockTicks.forEach(owner.level().getBlockTicks()::schedule);fluidTicks.forEach(owner.level().getFluidTicks()::schedule);
            restore(game.config(),config);mana.score(net.minecraft.world.scores.ScoreHolder.forNameOnly("danmaku_staff_mana_use"),"lbc.math").set(configuredCost);
            var board=game.server().getScoreboard();for(var p:List.of(owner,other))if(p.getTeam()==team)board.removePlayerFromTeam(p.getScoreboardName(),team);
            if(oldOwnerTeam!=null)board.addPlayerToTeam(owner.getScoreboardName(),oldOwnerTeam);if(oldOtherTeam!=null)board.addPlayerToTeam(other.getScoreboardName(),oldOtherTeam);board.removePlayerTeam(team);
            saved.restore(game);otherSaved.restore(game);game.players().save();game.items().magic().flushCleansing();
            }finally{for(var entry:protectedBystanders.entrySet()){
                var player=game.server().getPlayerList().getPlayer(entry.getKey());if(player==null)continue;
                if(entry.getValue())player.entityTags().add("strict_map_object");else player.entityTags().remove("strict_map_object");
            }}
        }
    }
    public static void run(GameController game){
        require(running==null,"one fixture at a time");running=new Fixture(game);
        try{running.initialize();}catch(RuntimeException|Error error){try{running.close();}finally{running=null;}throw error;}
    }
    public static void tick(GameController game){
        if(running==null)return;var fixture=running;
        try{if(fixture.step()){fixture.close();running=null;SkyWars2.LOGGER.info("[check] PASS danmaku");}}
        catch(Throwable error){try{fixture.close();}catch(Throwable cleanup){error.addSuppressed(cleanup);}finally{running=null;}SkyWars2.LOGGER.error("[check] FAIL danmaku",error);}
    }
    private static List<Entity> retained;
    private static String retainedEpoch;
    /** Create immediately before other retained pause probes; restore the participant before returning. */
    public static void stopProbe(GameController game){
        var owner=game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha"));var service=game.items().danmaku();
        require(running==null&&retained==null&&owner!=null&&game.canUseGameplayItems(owner)&&service.count()==0&&service.remaining(owner)==0&&cleanAttribution(game,owner),"exclusive native retained stop probe");
        require(!game.items().timeStop().stopped(owner.level())&&!owner.entityTags().contains("time_stopped"),"retained probe runs before pause fixtures");var saved=new Saved(game,owner);
        try{
            var result=game.lbc().rollTable(owner.level(),owner.position(),owner,"lbc:ported/danmaku_staff");require(result.size()==1,"real retained ordinary loot");var stack=result.getFirst();
            owner.setItemInHand(InteractionHand.MAIN_HAND,stack);owner.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);owner.setShiftKeyDown(false);game.items().mana().noMagic(owner,0);game.items().mana().set(owner,1000);
            require(owner.gameMode.useItem(owner,owner.level(),stack,InteractionHand.MAIN_HAND).consumesAction(),"actual native retained volley input");service.tick();require(!service.cards().isEmpty(),"actual service tick emitted retained cards");
            owner.setShiftKeyDown(true);game.items().mana().score(owner,"danmaku_score").set(1500);require(owner.gameMode.useItem(owner,owner.level(),stack,InteractionHand.MAIN_HAND).consumesAction()&&service.bombs().size()==1,"native zero-mana retained bomb input");
            var actors=new ArrayList<Entity>();for(var card:service.cards()){actors.add(card.display);card.display.entityTags().add("time_stopped");card.display.setPos(owner.position().add(0,40,0));}
            for(var bomb:service.bombs()){actors.add(bomb.display);bomb.display.entityTags().add("time_stopped");}
            retained=List.copyOf(actors);retainedEpoch=game.items().epoch();
        }catch(RuntimeException|Error error){service.forget(owner);retained=null;retainedEpoch=null;throw error;}
        finally{saved.restore(game);game.items().magic().flushCleansing();}
        SkyWars2.LOGGER.info("[check] PASS danmaku-stop-probe");
    }
    public static void cleanup(GameController game){
        var actors=retained;require(actors!=null&&!actors.isEmpty(),"retained native cards and bomb exist");
        try{require(!game.items().currentEpoch(retainedEpoch)&&game.items().danmaku().count()==0&&actors.stream().allMatch(Entity::isRemoved),"actual match stop changes epoch and discards every retained native card and shell");}
        finally{actors.forEach(Entity::discard);retained=null;retainedEpoch=null;}
        SkyWars2.LOGGER.info("[check] PASS danmaku-cleanup");
    }
}
