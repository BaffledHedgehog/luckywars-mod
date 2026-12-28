package me.skywars2.game;

import java.util.*;
import me.skywars2.SkyWars2;
import me.skywars2.game.items.weapons.melee.LbcFatherFrostStaff;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Native spear components, native jab/charge contacts, and an exact tick-based existing Frost enclosure. */
public final class FatherFrostStaffChecks {
    private FatherFrostStaffChecks(){}
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("Father Frost staff: "+why);}
    public static void run(GameController game){
        var advancement=Objects.requireNonNull(game.server().getAdvancements().get(Identifier.parse(LbcFatherFrostStaff.ADVANCEMENT)));
        try(var f=new WoolBucketChecks.Fixture(game,false)){
            f.prepareParticipants();var owner=f.owner();var other=f.other();var frost=game.items().frost();
            var completed=new HashSet<String>();other.getAdvancements().getOrStartProgress(advancement).getCompletedCriteria().forEach(completed::add);
            var ownCompleted=new HashSet<String>();owner.getAdvancements().getOrStartProgress(advancement).getCompletedCriteria().forEach(ownCompleted::add);
            var mobs=new ArrayList<Cow>();
            try{
                var stacks=game.lbc().rollTable(f.level(),owner.position(),owner,"lbc:new_year/father_frost_staff");
                require(stacks.size()==1&&stacks.getFirst().is(LbcFatherFrostStaff.ITEM),"canonical native spear item");
                var staff=stacks.getFirst();var vanilla=Items.NETHERITE_SPEAR.getDefaultInstance();
                require(staff.is(ItemTags.SPEARS)&&staff.getCount()==1&&staff.getMaxStackSize()==1&&staff.getMaxDamage()==vanilla.getMaxDamage(),"native spear tag and netherite durability");
                require(Objects.equals(staff.get(DataComponents.ATTRIBUTE_MODIFIERS),vanilla.get(DataComponents.ATTRIBUTE_MODIFIERS))
                        &&Objects.equals(staff.get(DataComponents.KINETIC_WEAPON),vanilla.get(DataComponents.KINETIC_WEAPON))
                        &&Objects.equals(staff.get(DataComponents.PIERCING_WEAPON),vanilla.get(DataComponents.PIERCING_WEAPON))
                        &&Objects.equals(staff.get(DataComponents.ATTACK_RANGE),vanilla.get(DataComponents.ATTACK_RANGE))
                        &&Objects.equals(staff.get(DataComponents.REPAIRABLE),vanilla.get(DataComponents.REPAIRABLE)),"both actual vanilla netherite attack modes, reach and repair material");
                var lunge=f.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LUNGE);
                require(EnchantmentHelper.getItemEnchantmentLevel(lunge,staff)==5,"native Lunge V");
                owner.setItemInHand(InteractionHand.MAIN_HAND,staff);owner.setItemInHand(InteractionHand.OFF_HAND,net.minecraft.world.item.ItemStack.EMPTY);
                owner.setYRot(0);owner.setXRot(0);owner.getFoodData().setFoodLevel(20);
                var at=owner.position().add(0,0,3);
                var cow=new Cow(EntityTypes.COW,f.level());cow.setPos(at);cow.setNoAi(true);cow.setNoGravity(true);
                cow.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1000);cow.setHealth(1000);mobs.add(cow);require(f.level().addFreshEntity(cow),"native mob target");
                owner.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,cow.getBoundingBox().getCenter());
                var cell=cow.blockPosition();var before=f.level().getBlockState(cell);
                staff.get(DataComponents.PIERCING_WEAPON).attack(owner,EquipmentSlot.MAINHAND);
                require(cow.getHealth()<1000&&frost.isFrozen(cow)&&frost.cold(cow)==0,"real native spear jab freezes instantly without cold: health="+cow.getHealth()+", frozen="+frost.isFrozen(cow)+", source="+cow.getLastDamageSource());
                frost.second();require(frost.isFrozen(cow),"global second boundary cannot shorten a fresh one-second freeze");
                frost.add(cow,owner);frost.addCold(cow,owner,20);
                require(frost.cold(cow)==0,"frozen targets cannot bank more cold");
                for(int i=0;i<12;i++){
                    frost.tick();require(f.level().getBlockState(cell)==before,"no solid ice in the spear's path before tick 13");
                }
                frost.tick();require(f.level().getBlockState(cell).is(Blocks.ICE),"ice appears on active tick 13");
                for(int i=13;i<19;i++)frost.tick();require(frost.isFrozen(cow),"full nineteen active ticks retain freeze");
                frost.tick();require(!frost.isFrozen(cow)&&frost.cold(cow)==0,"twentieth active tick releases shared motion and ice");
                require(f.level().getBlockState(cell)==before,"short ice lease restores original cell");
                cow.damageCooldownTime=0;cow.setInvulnerableTime(0);cow.setHealth(1000);cow.setPos(at);
                owner.setDeltaMovement(new Vec3(0,0,1.5));owner.setKnownMovement(new Vec3(0,0,1.5));
                require(owner.gameMode.useItem(owner,f.level(),staff,InteractionHand.MAIN_HAND) instanceof net.minecraft.world.InteractionResult.Success&&owner.isUsingItem(),"real native spear charge starts");
                staff.get(DataComponents.KINETIC_WEAPON).damageEntities(staff,staff.getUseDuration(owner)-20,owner,EquipmentSlot.MAINHAND);
                require(cow.getHealth()<1000&&frost.isFrozen(cow)&&frost.cold(cow)==0,"real native kinetic spear contact uses the same direct freeze: health="+cow.getHealth()+", frozen="+frost.isFrozen(cow)+", source="+cow.getLastDamageSource());
                owner.stopUsingItem();owner.setDeltaMovement(Vec3.ZERO);owner.setKnownMovement(Vec3.ZERO);frost.clear(cow);cow.discard();
                f.move(other,owner.position().add(0,0,3));other.damageCooldownTime=0;other.setInvulnerableTime(0);other.setHealth(1000);
                staff.get(DataComponents.PIERCING_WEAPON).attack(owner,EquipmentSlot.MAINHAND);
                require(frost.isFrozen(other)&&owner.getAdvancements().getOrStartProgress(advancement).isDone(),"actual enemy player freeze unlocks North Pole achievement");
                game.items().timeStop().begin(f.level(),100);
                try{for(int i=0;i<25;i++)frost.tick();require(frost.isFrozen(other)&&!f.level().getBlockState(other.blockPosition()).is(Blocks.ICE),"Time Stop pauses freeze and its enclosure delay");}
                finally{game.items().timeStop().end(f.level());}
                for(int i=0;i<20;i++)frost.tick();require(!frost.isFrozen(other),"freeze resumes and thaws cleanly");
                for(int i=0;i<10;i++)frost.add(other,owner);
                require(frost.frozenSeconds(other)==10&&!frost.freezeDirect(other,owner,20)&&frost.frozenSeconds(other)==10,"short weapon freeze never truncates an existing ten-second freeze");
            }finally{
                owner.stopUsingItem();frost.clear(other);
                for(var mob:mobs){frost.clear(mob);mob.discard();}
                for(var criterion:advancement.value().criteria().keySet()){
                    if(ownCompleted.contains(criterion))owner.getAdvancements().award(advancement,criterion);else owner.getAdvancements().revoke(advancement,criterion);
                    if(completed.contains(criterion))other.getAdvancements().award(advancement,criterion);else other.getAdvancements().revoke(advancement,criterion);
                }
            }
        }
        SkyWars2.LOGGER.info("[check] PASS father-frost-staff (native netherite spear components/LungeV/tag, real jab and kinetic contacts, no cold, exact20 active ticks across global second/Time Stop, player freeze advancement, longer freeze preserved)");
    }
}
