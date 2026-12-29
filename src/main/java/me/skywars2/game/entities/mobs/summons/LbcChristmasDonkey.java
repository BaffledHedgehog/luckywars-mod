package me.skywars2.game.entities.mobs.summons;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import me.skywars2.SkyWars2;
import me.skywars2.game.GameController;
import me.skywars2.game.entities.LbcDimensionItems;
import me.skywars2.game.world.terrain.TeleportMomentum;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display.ItemDisplay;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Donkey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;

/** An ordinary saddled pack donkey; its native charged jump starts a two second gaze boost. */
public final class LbcChristmasDonkey {
    public static final String TAG="skywars2.christmas_donkey";
    private static final String SEAT="skywars2.christmas_donkey_seat";
    public static final int FLIGHT_TICKS=40;
    public static final Item EGG=registerEgg();
    private final GameController game;
    private final Map<Donkey,Flight> donkeys=new LinkedHashMap<>();
    private static final class Flight {
        final Donkey donkey;
        int remaining;
        ItemDisplay seat;
        Flight(Donkey donkey){this.donkey=donkey;}
    }
    public LbcChristmasDonkey(GameController game){this.game=game;}
    public static void register(){}
    private static Item registerEgg(){
        var key=ResourceKey.create(Registries.ITEM,Identifier.parse("skywars2:christmas_donkey_egg"));
        var model=Identifier.parse("lbc:christmas_donkey");
        var tag=new CompoundTag();tag.putInt("christmas_donkey",1);
        var properties=new Item.Properties(){@Override public Identifier effectiveModel(){return model;}}
                .setId(key).stacksTo(1).overrideDescription("christmas_donkey")
                .component(DataComponents.ITEM_MODEL,model).component(DataComponents.CUSTOM_DATA,CustomData.of(tag));
        return Registry.register(BuiltInRegistries.ITEM,key,new LbcMarkerEggItem(properties){
            @Override public Item getPolymerItem(ItemStack stack,PacketContext context){return Items.DONKEY_SPAWN_EGG;}
            @Override protected InteractionResult activate(ServerPlayer player,InteractionHand hand,Vec3 at,BlockPos block){
                var game=SkyWars2.game();
                if(game==null||!game.items().christmasDonkey().spawn(player,at))return InteractionResult.FAIL;
                player.getItemInHand(hand).consume(1,player);return InteractionResult.SUCCESS;
            }
        });
    }
    public boolean spawn(ServerPlayer player,Vec3 at){
        if(!game.canUseGameplayItems(player)||!LbcDimensionItems.ordinary(player)||game.items().actionsBlocked(player)
                ||!player.level().hasChunkAt(BlockPos.containing(at))||game.items().magic().suppressed(player)
                ||game.items().magic().suppressedAt(player.level(),at))return false;
        var donkey=new Donkey(EntityTypes.DONKEY,player.level());
        donkey.setPos(at);donkey.setAge(0);donkey.setTamed(true);donkey.setOwner(player);
        // These are the natural upper endpoints of vanilla horse breeding attributes.
        donkey.getAttribute(Attributes.MAX_HEALTH).setBaseValue(30);
        donkey.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.3375);
        donkey.getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(1);
        donkey.setHealth(30);donkey.setPersistenceRequired();
        donkey.setItemSlot(EquipmentSlot.SADDLE,new ItemStack(Items.SADDLE));
        donkey.getSlot(499).set(new ItemStack(Items.CHEST));
        donkey.setCustomName(Component.translatableWithFallback("skywars2.kit.christmas_donkey.name","Рождественский осёл"));
        donkey.setCustomNameVisible(true);
        donkey.entityTags().addAll(List.of(TAG,"strictMapObject"));game.items().markCurrentItemEpoch(donkey);
        if(!player.level().noCollision(donkey)||!player.level().addFreshEntity(donkey)){donkey.discard();return false;}
        loaded(donkey);return true;
    }
    public void loaded(Entity entity){
        if(entity instanceof Donkey donkey&&donkey.entityTags().contains(TAG)){
            var state=donkeys.computeIfAbsent(donkey,Flight::new);
            state.remaining=Math.clamp(game.items().mana().score(donkey,"sprint_timer").get(),0,FLIGHT_TICKS);
            for(var passenger:donkey.getPassengers())if(passenger instanceof ItemDisplay seat&&seat.entityTags().contains(SEAT))state.seat=seat;
        }
    }
    public void unloaded(Entity entity){if(entity instanceof Donkey donkey)donkeys.remove(donkey);}
    /** Called only by the native server charged-jump command, never ordinary walking. */
    public void jump(AbstractHorse horse){
        if(!(horse instanceof Donkey donkey)||!donkey.entityTags().contains(TAG))return;
        var state=donkeys.get(donkey);if(state==null){loaded(donkey);state=donkeys.get(donkey);}
        var rider=rider(donkey);
        if(state==null||state.remaining>0||state.seat!=null||rider==null||!donkey.onGround()
                ||!game.canUseGameplayItems(rider)||game.items().timeStop().frozen(donkey))return;
        var seat=new ItemDisplay(EntityTypes.ITEM_DISPLAY,donkey.level());seat.setPos(donkey.position());
        seat.entityTags().addAll(List.of(SEAT,"strictMapObject"));game.items().markCurrentItemEpoch(seat);
        rider.stopRiding();
        if(!rider.level().addFreshEntity(seat)||!seat.startRiding(donkey,true,false)||!rider.startRiding(seat,true,false)){
            seat.discard();rider.startRiding(donkey,true,false);return;
        }
        // Twilight uses an empty display passenger to retain server movement authority.
        state.seat=seat;state.remaining=FLIGHT_TICKS;mirror(state);
        donkey.setOnGround(false);thrust(state,rider);
    }
    private static ServerPlayer rider(Donkey donkey){
        for(var passenger:donkey.getIndirectPassengers())if(passenger instanceof ServerPlayer player&&player.isAlive()&&!player.isSpectator())return player;
        return null;
    }
    private void mirror(Flight state){game.items().mana().score(state.donkey,"sprint_timer").set(state.remaining);}
    private static void thrust(Flight state,ServerPlayer rider){
        var direction=rider.getLookAngle();state.donkey.setYRot(rider.getYRot());state.donkey.setXRot(rider.getXRot());
        state.donkey.setDeltaMovement(new Vec3(quantized(direction.x),quantized(direction.y),quantized(direction.z)));
        state.donkey.needsSync=true;
    }
    private static double quantized(double value){return Math.floor(value*10000)*.0001;}
    public void tick(){
        if(!game.server().tickRateManager().runsNormally()||game.server().tickRateManager().isFrozen())return;
        for(var state:List.copyOf(donkeys.values())){
            var donkey=state.donkey;
            if(donkey.isRemoved()||!donkey.isAlive()){release(state);donkeys.remove(donkey);continue;}
            if(!game.items().currentEpoch(donkey)||!game.playing()||game.stage()==GameController.Stage.ENDING){
                release(state);donkey.discard();donkeys.remove(donkey);continue;
            }
            if(donkey.level() instanceof net.minecraft.server.level.ServerLevel level
                    &&game.items().magic().suppressedAt(level,donkey.position())){
                if(state.seat!=null)state.seat.discard();
                donkeys.remove(donkey);donkey.kill(level);continue;
            }
            if(game.items().timeStop().stopped((net.minecraft.server.level.ServerLevel)donkey.level())||game.items().timeStop().frozen(donkey))continue;
            var rider=rider(donkey);
            if(state.remaining>0){
                if(rider==null||!LbcDimensionItems.ordinary(rider)||!game.canUseGameplayItems(rider)){
                    state.remaining=0;mirror(state);release(state);continue;
                }
                if(state.remaining%2==0)thrust(state,rider);
                state.remaining--;mirror(state);
            }
            // After the boost, keep native gravity/collision until landing before returning client control.
            if(state.remaining==0&&state.seat!=null&&(donkey.onGround()||rider==null))release(state);
        }
    }
    private static void release(Flight state){
        if(state.seat==null)return;
        var rider=rider(state.donkey);var velocity=state.donkey.getDeltaMovement();
        state.seat.discard();state.seat=null;
        if(rider!=null&&!state.donkey.isRemoved()&&state.donkey.isAlive()&&rider.startRiding(state.donkey,true,false))
            TeleportMomentum.handoffVehicle(rider,state.donkey,velocity);
    }
    public void stop(){
        for(var state:List.copyOf(donkeys.values())){release(state);state.donkey.discard();}
        donkeys.clear();
    }
}
