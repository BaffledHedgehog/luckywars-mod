package me.skywars2.game.items.gadgets;

import java.util.*;
import me.skywars2.SkyWars2;
import me.skywars2.game.GameController;
import me.skywars2.game.ElementalGrimoireChecks;
import me.skywars2.game.combat.LbcSpellSource;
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
            fixture.initialize();var p=fixture.owner;var level=p.level();var before=entities(game);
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
                p.entityTags().add("time_stopped");
                try{require(!service.use(p,InteractionHand.MAIN_HAND)&&stack.getCount()==2,"personal freeze admission");}
                finally{p.entityTags().remove("time_stopped");}
                game.items().timeStop().begin(level,40);
                try{require(!service.use(p,InteractionHand.MAIN_HAND)&&stack.getCount()==2,"dimension freeze admission");}
                finally{game.items().timeStop().end(level);}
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
                for(int i=0;i<150;i++)service.advance();require(service.count()==1&&boat.position().distanceTo(target.add(0,40,0))<.8,"native family follows actual midpoint clock");
                for(int i=150;i<299;i++)service.advance();require(service.count()==1&&!boat.isRemoved(),"flight remains alive through tick299");
                fixture.recording.packets.clear();
                service.advance();require(family.stream().allMatch(Entity::isRemoved),"tick300 explosion finale removes sleigh family");
                require(fixture.recording.packets.stream().filter(net.minecraft.network.protocol.game.ClientboundExplodePacket.class::isInstance).count()==7,
                        "seven actual native explosion packets, one per donkey and Santa");
                require(service.snapshot().stream().allMatch(Display.ItemDisplay.class::isInstance),"released presents remain after sleigh finale");
                for(int i=0;i<241;i++)service.advance();require(service.count()==0&&service.snapshot().isEmpty(),"last released presents finish with bounded lifetime");
                // Invoke each real finite operation directly, so random luck cannot hide an absent outcome.
                var flight=new LbcSantaContract.Flight(p,game.items().epoch(),p.position(),new Vec3(1,0,0));
                for(int selected=0;selected<4;selected++){
                    var existing=entities(game);service.outcome(flight,p,p.position().add(3,0,0),selected);
                    var produced=entities(game);produced.removeAll(existing);require(!produced.isEmpty(),"native gift branch "+selected+" publishes payload");
                    if(selected==0)require(produced.stream().anyMatch(e->e instanceof PrimedTnt t&&t.getFuse()==40&&LbcSpellSource.unownedHazard(t)),"native 40-tick ownerless TNT");
                    if(selected==1)require(produced.stream().anyMatch(e->e instanceof Mob&&e.getType().getCategory()==MobCategory.MONSTER
                            &&e.getType()!=EntityTypes.WITHER&&e.getType()!=EntityTypes.ENDER_DRAGON&&e.getType()!=EntityTypes.WARDEN&&LbcSpellSource.unownedHazard(e)),"wild vanilla hostile excludes bosses");
                    if(selected>=2)require(produced.stream().anyMatch(ItemEntity.class::isInstance),"existing trap/public mod item native dropped stack");
                    produced.forEach(Entity::discard);
                }
                require(service.use(p,InteractionHand.MAIN_HAND)&&stack.isEmpty(),"second accepted use consumes remaining token");
                var last=service.snapshot();service.forget(p);require(service.count()==1&&last.stream().noneMatch(Entity::isRemoved),"accepted consumable survives author leave/death cleanup hook");
                service.stop();require(service.count()==0&&last.stream().allMatch(Entity::isRemoved),"match/reset stop removes family");
            }finally{
                service.stop();level.setBlock(floor,old,3);
                var fresh=entities(game);fresh.removeAll(before);fresh.forEach(Entity::discard);
                for(var entry:criteria.entrySet())if(entry.getValue())p.getAdvancements().award(advancement,entry.getKey());else p.getAdvancements().revoke(advancement,entry.getKey());
                p.getStats().setValue(p,net.minecraft.stats.Stats.ITEM_USED.get(LbcSantaContract.TOKEN),oldStat);
            }
        }
        SkyWars2.LOGGER.info("[check] PASS santa-contract (canonical native token, no-target/freeze refusal, one-use advancement, boat/drowned/six donkey leashes, actual 300-step target-centered flight/freeze/finale, late presents, four native payloads, author-independent lifetime/reset cleanup)");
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
