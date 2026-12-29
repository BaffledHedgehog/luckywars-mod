package me.skywars2.game.items.gadgets;

import java.util.*;
import me.skywars2.SkyWars2;
import me.skywars2.game.GameController;
import me.skywars2.game.ElementalGrimoireChecks;
import me.skywars2.game.combat.LbcSpellSource;
import me.skywars2.game.entities.mobs.summons.LbcSpecialEggs.Kind;
import me.skywars2.game.items.ItemData;
import me.skywars2.game.items.drops.LbcChaosTraps.SantaTrap;
import me.skywars2.game.items.drops.LbcSpecialDrops;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Native bodies, finite branch operations, and transactional hand/owner lifecycle checks. */
public final class SantaContractChecks {
    private SantaContractChecks(){}
    private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException("Santa contract: "+message);}
    private static Set<Entity> entities(GameController game){var out=Collections.newSetFromMap(new IdentityHashMap<Entity,Boolean>());game.maps().level().getAllEntities().forEach(out::add);return out;}
    public static void run(GameController game){
        var service=new LbcSantaContract(game);
        try(var fixture=new ElementalGrimoireChecks.Fixture(game)){
            // Keep the full 80-block path in the resident center, independent of the random spawn island.
            var originLevel=fixture.owner.level();
            // Fixture preparation only: runtime flights still never load terrain synchronously.
            for(int x=-3;x<=3;x++)for(int z=-1;z<=0;z++)originLevel.getChunk(x,z);
            fixture.owner.teleportTo(originLevel,.5,Math.min(240,originLevel.getMaxY()-40),.5,Set.of(),0,0,true);
            fixture.initialize();var p=fixture.owner;var level=p.level();var before=entities(game);
            var random=me.skywars2.game.match.checkpoints.MatchRandomState.capture(level.getRandom());
            var floor=BlockPos.containing(p.position()).below(5);var old=level.getBlockState(floor);
            var advancement=game.server().getAdvancements().get(Identifier.parse("lbc:true_advancements/event/new_year/santa_contract"));
            require(advancement!=null,"canonical accepted-use advancement exists");
            var criteria=new LinkedHashMap<String,Boolean>();for(var criterion:advancement.value().criteria().keySet())
                criteria.put(criterion,p.getAdvancements().getOrStartProgress(advancement).getCriterion(criterion).isDone());
            int oldStat=p.getStats().getValue(net.minecraft.stats.Stats.ITEM_USED.get(LbcSantaContract.TOKEN));
            try{
                var canonical=game.lbc().rollTable(level,p.position(),p,"lbc:new_year/santa_contract");
                require(canonical.size()==1&&canonical.getFirst().is(LbcSantaContract.TOKEN),"canonical loot is native token");
                require(LbcSantaContract.matches(canonical.getFirst())&&canonical.getFirst().get(DataComponents.ITEM_MODEL).equals(Identifier.parse("lbc:santa_contract")),"native flag/model");
                require(me.skywars2.game.items.ItemData.intValue(canonical.getFirst(),"spellitem",0)==1
                        &&me.skywars2.game.items.ItemData.intValue(canonical.getFirst(),"staff",0)==0
                        &&me.skywars2.game.items.wands.LbcBolts.reforgeTables(canonical.getFirst(),false).equals(List.of("transformables_spells")),"contract uses scroll reforging, not wand reforging");
                blockInput(game,p,canonical.getFirst());
                var stack=new ItemStack(LbcSantaContract.TOKEN,2);p.setItemInHand(InteractionHand.MAIN_HAND,stack);
                p.setXRot(-90);require(!service.use(p,InteractionHand.MAIN_HAND)&&stack.getCount()==2&&service.count()==0,"no looked-at resident target preserves actual stack");
                level.setBlock(floor,Blocks.STONE.defaultBlockState(),3);p.setXRot(90);p.setYRot(0);
                var field=new net.minecraft.world.entity.Marker(EntityTypes.MARKER,level);
                field.setPos(p.position().add(0,-22,0));field.entityTags().add("stopper_magic");game.items().magic().loaded(field);
                try{require(!game.items().magic().suppressed(p)&&!service.use(p,InteractionHand.MAIN_HAND)&&stack.getCount()==2&&service.count()==0,
                        "contract ray crosses anti-magic while caster remains outside");}
                finally{game.items().magic().unloaded(field);field.discard();}
                p.entityTags().add("time_stopped");
                try{require(!service.use(p,InteractionHand.MAIN_HAND)&&stack.getCount()==2,"personal freeze admission");}
                finally{p.entityTags().remove("time_stopped");}
                game.items().timeStop().begin(level,40);
                try{require(!service.use(p,InteractionHand.MAIN_HAND)&&stack.getCount()==2,"dimension freeze admission");}
                finally{game.items().timeStop().end(level);}
                soundRange(game,p,canonical.getFirst(),Vec3.atBottomCenterOf(floor.above()));
                require(service.use(p,InteractionHand.MAIN_HAND)&&stack.getCount()==1&&service.count()==1,"one correct right-click consumes one token");
                require(p.getAdvancements().getOrStartProgress(advancement).isDone(),"one valid use awards advancement");
                var family=service.snapshot();require(family.size()==8,"one boat, Santa and six donkeys");var boat=family.getFirst();
                require(boat.getType()==EntityTypes.OAK_BOAT&&family.get(1).getType()==EntityTypes.DROWNED&&family.get(1).getVehicle()==boat,"native Santa passenger");
                require(!family.get(1).isInvulnerable()&&!family.get(1).isOnFire()
                        &&((LivingEntity)family.get(1)).hasEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE),"fire-resistant Santa without artificial ignition or general invulnerability");
                for(var body:family.subList(2,8))require(body.getType()==EntityTypes.DONKEY&&body.isNoGravity()&&((Mob)body).isNoAi()
                        &&((Leashable)body).getLeashHolder()==boat,"six no-gravity no-AI donkey-to-boat leashes");
                var target=Vec3.atBottomCenterOf(floor.above());var expected=target.add(40,40,0);
                require(boat.position().distanceTo(expected)<.8,"flat local-left start centered on looked-at target");
                var end=LbcSantaContract.position(boat.position(),new Vec3(-1,0,0),300);
                require(Math.abs(end.distanceTo(boat.position())-80)<1e-8,"80 block flight at fifteen seconds");
                require(LbcSantaContract.position(boat.position(),new Vec3(-1,0,0),150).distanceTo(target.add(0,40,0))<.8,"crosses target overhead at midpoint");
                var start=boat.position();game.items().timeStop().begin(level,40);
                try{for(int i=0;i<20;i++)service.advance();require(boat.position().equals(start),"frozen dimension never advances flight clock");}
                finally{game.items().timeStop().end(level);}
                level.getRandom().setSeed(20261223L);
                var gifts=new GiftFlightProbe(service,boat);
                for(int i=0;i<150;i++)gifts.advance();require(service.count()==1&&boat.position().distanceTo(target.add(0,40,0))<.8,"native family follows actual midpoint clock");
                for(int i=150;i<299;i++)gifts.advance();require(service.count()==1&&!boat.isRemoved(),"flight remains alive through tick299: boat="+boat.position()+", removal="+boat.getRemovalReason()+", gifts="+gifts.seen.size());
                fixture.recording.packets.clear();
                gifts.advance();gifts.verify();require(family.stream().allMatch(Entity::isRemoved),"tick300 explosion finale removes sleigh family");
                require(fixture.recording.packets.stream().filter(net.minecraft.network.protocol.game.ClientboundExplodePacket.class::isInstance).count()==7,
                        "seven actual native explosion packets, one per donkey and Santa");
                require(service.snapshot().stream().allMatch(Display.ItemDisplay.class::isInstance),"released presents remain after sleigh finale");
                var gift=service.snapshot().getFirst();
                var shield=new net.minecraft.world.entity.Marker(EntityTypes.MARKER,level);
                shield.setPos(gift.position());shield.entityTags().add("stopper_magic");game.items().magic().loaded(shield);
                try{service.advance();require(gift.isRemoved(),"anti-magic removes a falling present after its sleigh is gone");}
                finally{game.items().magic().unloaded(shield);shield.discard();}
                for(int i=0;i<241;i++)service.advance();require(service.count()==0&&service.snapshot().isEmpty(),"last released presents finish with bounded lifetime");
                // Invoke each real finite operation directly, so random luck cannot hide an absent outcome.
                var flight=new LbcSantaContract.Flight(p,game.items().epoch(),p.position(),new Vec3(1,0,0));
                giftPools(game,service,flight);
                for(int selected=0;selected<4;selected++){
                    var existing=entities(game);service.outcome(flight,p,p.position().add(3,-2,0),selected);
                    var produced=entities(game);produced.removeAll(existing);require(!produced.isEmpty(),"native gift branch "+selected+" publishes payload");
                    if(selected==0)require(produced.stream().anyMatch(e->e instanceof PrimedTnt t&&t.getFuse()==40&&LbcSpellSource.unownedHazard(t)),"native 40-tick ownerless TNT");
                    if(selected==1)require(produced.stream().anyMatch(e->e instanceof Mob mob&&mob.getMaxHealth()<=100
                            &&LbcSpellSource.unownedHazard(e)),"wild non-boss lucky mob");
                    if(selected>=2)require(produced.stream().anyMatch(ItemEntity.class::isInstance)
                            ||selected==2&&produced.size()==1&&reactiveShish(produced.iterator().next()),
                            "native trap token, single reactive Shish or public item");
                    produced.forEach(Entity::discard);
                }
                require(service.use(p,InteractionHand.MAIN_HAND)&&stack.isEmpty(),"second accepted use consumes remaining token");
                var last=service.snapshot();service.forget(p);require(service.count()==1&&last.stream().noneMatch(Entity::isRemoved),"accepted consumable survives author leave/death cleanup hook");
                service.stop();require(service.count()==0&&last.stream().allMatch(Entity::isRemoved),"match/reset stop removes family");
                p.setItemInHand(InteractionHand.MAIN_HAND,canonical.getFirst().copy());
                require(service.use(p,InteractionHand.MAIN_HAND),"flight for interception");
                var intercepted=service.snapshot();
                var blocker=new net.minecraft.world.entity.Marker(EntityTypes.MARKER,level);
                blocker.setPos(intercepted.get(2).position());blocker.entityTags().add("stopper_magic");game.items().magic().loaded(blocker);
                try{service.advance();require(service.count()==0&&intercepted.stream().allMatch(Entity::isRemoved),"anti-magic removes the sleigh family");}
                finally{game.items().magic().unloaded(blocker);blocker.discard();}
            }finally{
                service.stop();level.setBlock(floor,old,3);
                clearSpruce(game,floor.above());
                clearSpruce(game,floor.offset(3,3,0));
                var fresh=entities(game);fresh.removeAll(before);fresh.forEach(Entity::discard);
                for(var entry:criteria.entrySet())if(entry.getValue())p.getAdvancements().award(advancement,entry.getKey());else p.getAdvancements().revoke(advancement,entry.getKey());
                p.getStats().setValue(p,net.minecraft.stats.Stats.ITEM_USED.get(LbcSantaContract.TOKEN),oldStat);
                random.restore(level.getRandom());
            }
        }
        SkyWars2.LOGGER.info("[check] PASS santa-contract (native block input, spell reforge, contract volume 1000 within and beyond 100 blocks, sevenfold mean gift rate with four-block disk scatter, actual 300-step flight/freeze/finale, late presents, four native payloads, one reactive Shish spruce without a forest marker, author-independent lifetime/reset cleanup)");
    }
    private static boolean reactiveShish(Entity entity){
        return entity instanceof Mob mob&&mob.getType()==EntityTypes.ZOMBIE&&mob.isBaby()
                &&mob.getLootTable().filter(key->key.identifier().toString().equals("lbc:reactive_shish")).isPresent()
                &&LbcSpellSource.unownedHazard(mob);
    }
    private static void clearSpruce(GameController game,BlockPos root){
        var level=game.maps().level();
        // The fixture reserves air here. A real falling gift can also reach the single target block.
        for(var pos:BlockPos.betweenClosed(root.offset(-3,0,-3),root.offset(3,6,3))){
            var state=level.getBlockState(pos);
            if(state.is(Blocks.SPRUCE_LOG)||state.is(Blocks.SPRUCE_LEAVES))level.setBlock(pos,Blocks.AIR.defaultBlockState(),2|16);
        }
    }
    private static void singleSpruce(GameController game,LbcSantaContract.Flight flight,Vec3 at){
        var root=BlockPos.containing(at);
        var before=entities(game);
        var tokens=game.items().chaosTraps().spawnSanta(flight.level,flight.author,at,SantaTrap.FOREST);
        var added=entities(game);added.removeAll(before);
        require(tokens.isEmpty()&&added.size()==1&&reactiveShish(added.iterator().next()),
                "one original reactive Shish, no forest marker or token");
        var shish=added.iterator().next();
        require(game.items().currentEpoch(shish)&&shish.blockPosition().distManhattan(root)<=7,
                "reactive Shish at gift tree");
        int logs=0,leaves=0;
        for(var pos:BlockPos.betweenClosed(root.offset(-3,0,-3),root.offset(3,6,3))){
            var state=flight.level.getBlockState(pos);
            if(state.is(Blocks.SPRUCE_LOG)){
                require(pos.getX()==root.getX()&&pos.getZ()==root.getZ(),"single trunk centered at gift");
                logs++;
            }else if(state.is(Blocks.SPRUCE_LEAVES))leaves++;
        }
        require(logs==6&&leaves>0&&flight.level.getBlockState(root).is(Blocks.SPRUCE_LOG),"one spruce at impact");
        shish.discard();
        clearSpruce(game,root);
    }
    private static void giftPools(GameController game,LbcSantaContract service,LbcSantaContract.Flight flight){
        var at=flight.author.position().add(3,0,0);
        var allowed=EnumSet.of(Kind.SLAB,Kind.LOW_VEX,Kind.SARVATRA_CREEPER,Kind.FAT_SKELETON,
                Kind.LUCKY_PIG,Kind.HONEY_BEE,Kind.ANT);
        require(allowed.equals(Set.copyOf(LbcSantaContract.Gifts.MOBS)),"only direct lucky mob payloads");
        for(var kind:Kind.values()){
            var before=entities(game);
            service.luckyMob(flight,at,kind);
            var added=entities(game);added.removeAll(before);
            if(!allowed.contains(kind)){
                require(added.isEmpty(),"no boss or indirect token via "+kind);continue;
            }
            require(added.size()==1,"single actor from "+kind);
            var actor=added.iterator().next();
            var payload=new ItemStack(kind.item()).get(DataComponents.ENTITY_DATA);
            require(actor instanceof Mob mob&&mob.getType()==payload.type()&&mob.isAlive()&&mob.getMaxHealth()<=100
                    &&mob.position().distanceToSqr(at)<1e-8&&LbcSpellSource.unownedHazard(mob)
                    &&game.items().currentEpoch(mob),"native positioned, unowned and epoch-bound "+kind);
            actor.discard();
        }
        var expected=new HashSet<>(List.of("explode","korrosion","creepers","bob","skeleton","vex","badspawner",
                "bullets","slab","evilluckyblock","zombietnt","aimbob","forest","ultraponos"));
        for(var trap:LbcSantaContract.Gifts.TRAPS){
            if(trap==SantaTrap.FOREST){
                require(expected.remove(trap.flag),"single gift spruce outcome");
                singleSpruce(game,flight,at.add(0,-2,0));
                continue;
            }
            var result=game.items().chaosTraps().spawnSanta(flight.level,flight.author,at,trap);
            require(result.size()==1,"one Santa token for "+trap);
            var token=result.getFirst();var stack=token.getItem();
            require(expected.remove(trap.flag)&&ItemData.intValue(stack,trap.flag,0)==1
                    &&LbcSpecialDrops.nativeRecognized(stack)&&!LbcSantaContract.ordinaryGift(stack)
                    &&token.position().distanceToSqr(at)<1e-8&&game.items().specialDrops().owner(token)==flight.author,
                    "canonical local trap with retained author "+trap);
            token.discard();
        }
        require(expected.isEmpty(),"all local trap entries represented");
        for(var key:List.of("shish","clone","hole","obsidian","screamer","sauvojen_tuntija","hohol","potion")){
            var forbidden=game.lbc().rollTable(flight.level,at,flight.author,"lbc:items/trap_"+key);
            require(!forbidden.isEmpty()&&forbidden.stream().noneMatch(LbcSantaContract::ordinaryGift),
                    "blocked public pool bypass "+key);
        }
    }

    private static final class GiftFlightProbe {
        final LbcSantaContract service;final Entity boat;final Set<UUID> seen=new HashSet<>();
        int ticks,quadrants,lastBirth=-2;boolean consecutive;double widest;long total,peak;
        GiftFlightProbe(LbcSantaContract service,Entity boat){this.service=service;this.boat=boat;}
        void advance(){
            long start=System.nanoTime();service.advance();long elapsed=System.nanoTime()-start;total+=elapsed;peak=Math.max(peak,elapsed);
            int births=0;
            for(var entity:service.snapshot())if(entity instanceof Display.ItemDisplay&&seen.add(entity.getUUID())){
                births++;var offset=entity.position().subtract(boat.position());double radius=offset.horizontalDistance();
                require(radius<=4+1e-8,"every actual new gift starts inside horizontal radius4");
                require(Math.abs(offset.y+LbcSantaContract.giftStep(1))<1e-8,"scatter preserves launch height and native falling clock");
                widest=Math.max(widest,radius);quadrants|=1<<((offset.x>=0?1:0)+(offset.z>=0?2:0));
            }
            require(births<=1,"smooth per-tick spawning, not seven stacked gifts every five ticks");
            if(births>0){consecutive|=lastBirth==ticks-1;lastBirth=ticks;}ticks++;
        }
        void verify(){
            require(ticks==300&&seen.size()>=170&&seen.size()<=250,"native seeded flight produces around210 gifts instead of30");
            require(consecutive&&quadrants==15&&widest>3.5,"actual drops cover full disk and consecutive active ticks");
            SkyWars2.LOGGER.info("[check] Santa flight: {} gifts/300 active ticks, max scatter={} blocks, total={} ms, peak={} ms",seen.size(),widest,total/1e6,peak/1e6);
        }
    }
    private static void soundRange(GameController game,net.minecraft.server.level.ServerPlayer owner,ItemStack canonical,Vec3 origin){
        var viewer=Objects.requireNonNull(game.server().getPlayerList().getPlayer(me.skywars2.game.GameChecks.offlineUuid("TestBeta")));
        var saved=new me.skywars2.game.GameChecks.WandThirdPlayerState(viewer,game.items().mana());
        var held=owner.getMainHandItem();var service=new LbcSantaContract(game);
        try(var client=new me.skywars2.game.RegenerationBeltChecks.ScheduledClient(game,viewer)){
            for(double distance:new double[]{60,100,100.5}){
                viewer.setPos(origin.add(distance,0,0));client.packets().clear();
                owner.setItemInHand(InteractionHand.MAIN_HAND,canonical.copy());
                require(service.use(owner,InteractionHand.MAIN_HAND),"actual contract cast for native sound range probe");
                var heard=client.packets().stream().filter(net.minecraft.network.protocol.game.ClientboundSoundPacket.class::isInstance)
                        .map(net.minecraft.network.protocol.game.ClientboundSoundPacket.class::cast)
                        .filter(packet->packet.getSound().value().location().toString().equals("minecraft:lbcsounds.santa_contract")).toList();
                require(heard.size()==1,"contract sound also reaches listeners beyond 100 blocks");
                if(!heard.isEmpty()){
                    var packet=heard.getFirst();var at=new Vec3(packet.getX(),packet.getY(),packet.getZ());
                    require(packet.getVolume()==1000&&packet.getPitch()==1&&at.distanceTo(viewer.position())>40,"contract music uses the source location and world-wide volume");
                }
                service.stop();
            }
        }finally{service.stop();owner.setItemInHand(InteractionHand.MAIN_HAND,held);saved.restore(game);}
    }
    private static void blockInput(GameController game,net.minecraft.server.level.ServerPlayer p,ItemStack canonical){
        var level=p.level();var at=p.blockPosition().below(2);var above=at.above();
        var old=level.getBlockState(at);var oldAbove=level.getBlockState(above);var nativeService=game.items().santaContract();
        require(nativeService.count()==0,"exclusive native input flight service");
        try(var client=new me.skywars2.game.RegenerationBeltChecks.ScheduledClient(game,p)){
            p.setXRot(90);p.setYRot(0);
            var hit=new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(at).add(0,.5,0),net.minecraft.core.Direction.UP,at,false);
            p.setItemInHand(InteractionHand.MAIN_HAND,canonical.copyWithCount(2));
            level.setBlock(at,Blocks.STONE.defaultBlockState(),3);
            p.connection.handleUseItemOn(new net.minecraft.network.protocol.game.ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,hit,1));
            p.connection.handleUseItem(new net.minecraft.network.protocol.game.ServerboundUseItemPacket(InteractionHand.MAIN_HAND,2,0,90));
            p.connection.handleClientTickEnd(net.minecraft.network.protocol.game.ServerboundClientTickEndPacket.INSTANCE);
            require(nativeService.count()==1&&p.getMainHandItem().getCount()==1,"real block-click and client air fallback admit exactly one flight and debit");
            nativeService.stop();
            level.setBlock(at,Blocks.CHEST.defaultBlockState(),3);
            var chest=p.gameMode.useItemOn(p,level,p.getMainHandItem(),InteractionHand.MAIN_HAND,hit);
            require(chest instanceof net.minecraft.world.InteractionResult.Success&&nativeService.count()==0&&p.getMainHandItem().getCount()==1,"native chest opens before contract use");
            p.closeContainer();
            level.setBlock(at,Blocks.STONE.defaultBlockState(),3);level.setBlock(above,Blocks.AIR.defaultBlockState(),3);
            p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(net.minecraft.world.item.Items.STONE,2));
            p.connection.handleUseItemOn(new net.minecraft.network.protocol.game.ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,hit,3));
            p.connection.handleUseItem(new net.minecraft.network.protocol.game.ServerboundUseItemPacket(InteractionHand.MAIN_HAND,4,0,90));
            p.connection.handleUseItemOn(new net.minecraft.network.protocol.game.ServerboundUseItemOnPacket(InteractionHand.OFF_HAND,hit,5));
            p.connection.handleClientTickEnd(net.minecraft.network.protocol.game.ServerboundClientTickEndPacket.INSTANCE);
            require(nativeService.count()==0&&p.getMainHandItem().getCount()==1&&level.getBlockState(above).is(Blocks.STONE),"offhand block placement retains priority over contract");
            p.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
        }finally{nativeService.stop();p.closeContainer();level.setBlock(at,old,3);level.setBlock(above,oldAbove,3);}
    }
}
