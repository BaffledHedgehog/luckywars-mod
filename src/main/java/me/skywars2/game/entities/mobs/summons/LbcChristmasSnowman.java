package me.skywars2.game.entities.mobs.summons;

import me.skywars2.SkyWars2;
import me.skywars2.game.GameController;
import me.skywars2.game.entities.LbcDimensionItems;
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
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Ordinary, damageable native snow golems; the shared summon owner also owns their native snowballs. */
public final class LbcChristmasSnowman {
    public static final String TAG="skywars2.christmas_snowman";
    public static final Item EGG=registerEgg();
    private final GameController game;
    public LbcChristmasSnowman(GameController game){this.game=game;}
    public static void register(){}
    private static Item registerEgg(){
        var key=ResourceKey.create(Registries.ITEM,Identifier.parse("skywars2:christmas_snowman_egg"));
        var model=Identifier.parse("minecraft:snow_golem_spawn_egg");
        var tag=new CompoundTag();tag.putInt("christmas_snowman",1);
        var properties=new Item.Properties(){@Override public Identifier effectiveModel(){return model;}}
                .setId(key).stacksTo(64).overrideDescription("new_year.christmas_snowman_egg")
                .component(DataComponents.ITEM_MODEL,model).component(DataComponents.CUSTOM_DATA,CustomData.of(tag));
        return Registry.register(BuiltInRegistries.ITEM,key,new LbcMarkerEggItem(properties){
            @Override public Item getPolymerItem(ItemStack stack,PacketContext context){return Items.SNOW_GOLEM_SPAWN_EGG;}
            @Override protected InteractionResult activate(ServerPlayer player,InteractionHand hand,Vec3 at,BlockPos block){
                var game=SkyWars2.game();
                if(game==null||!game.items().christmasSnowman().spawn(player,at))return InteractionResult.FAIL;
                player.getItemInHand(hand).consume(1,player);return InteractionResult.SUCCESS;
            }
        });
    }
    public boolean spawn(ServerPlayer owner,Vec3 at){
        if(!game.canUseGameplayItems(owner)||!LbcDimensionItems.ordinary(owner)||game.items().actionsBlocked(owner)
                ||!owner.level().hasChunkAt(BlockPos.containing(at)))return false;
        var mob=new KitSnowman(owner.level());mob.setPos(at);mob.setPersistenceRequired();
        mob.setCustomName(Component.translatable("new_year.christmas_snowman"));mob.entityTags().add(TAG);
        if(!owner.level().noCollision(mob)){mob.discard();return false;}
        return game.items().summons().attachNative(owner,mob,"christmas_snowman");
    }
    public boolean eligible(SnowGolem mob,LivingEntity target){
        return (target instanceof ServerPlayer||target instanceof Enemy)&&game.items().summons().canAttack(mob,target);
    }
    private final class KitSnowman extends SnowGolem {
        KitSnowman(Level level){super(EntityTypes.SNOW_GOLEM,level);}
        // A reloaded vanilla golem would lose this summon-specific target selector and owner lifecycle.
        @Override public boolean shouldBeSaved(){return false;}
        @Override public void registerGoals(){
            super.registerGoals();
            targetSelector.removeAllGoals(goal->true);
            targetSelector.addGoal(2,new NearestAttackableTargetGoal<>(this,LivingEntity.class,10,true,false,
                    (target,level)->eligible(this,target)));
        }
        @Override public boolean canAttack(LivingEntity target){return eligible(this,target)&&super.canAttack(target);}
    }
}
