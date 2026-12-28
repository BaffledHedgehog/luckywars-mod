package me.skywars2.game.items.weapons.melee;

import eu.pb4.polymer.core.api.item.SimplePolymerItem;
import me.skywars2.game.GameController;
import me.skywars2.game.combat.WeaponEnchantments;
import me.skywars2.game.entities.LbcDimensionItems;
import me.skywars2.game.items.ItemData;
import me.skywars2.game.items.LbcUtilityItemPrototypes;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A native netherite spear; both jab and kinetic contacts share the ordinary accepted-hit dispatcher. */
public final class LbcFatherFrostStaff {
    public static final String ADVANCEMENT="lbc:true_advancements/event/new_year/father_frost_staff";
    public static final Item ITEM=Registry.register(BuiltInRegistries.ITEM,Identifier.parse("skywars2:father_frost_staff"),
            new SimplePolymerItem(LbcUtilityItemPrototypes.deferredProperties("skywars2:father_frost_staff",
                    "/data/lbc/loot_table/new_year/father_frost_staff.json",Items.NETHERITE_SPEAR,1)
                    .overrideDescription("new_year.father_frost_staff"),Items.NETHERITE_SPEAR,true));
    private LbcFatherFrostStaff(){}
    public static void register(){}
    public static boolean matches(ItemStack stack){return !stack.isEmpty()&&(stack.is(ITEM)||ItemData.intValue(stack,"father_frost_staff",0)==1);}
    public static void hit(GameController game,LivingEntity victim,DamageSource source){
        if(!(source.getEntity() instanceof ServerPlayer owner)||source.getDirectEntity()!=owner
                ||!source.is(DamageTypes.PLAYER_ATTACK)&&!source.is(DamageTypes.SPEAR)
                ||!LbcDimensionItems.ordinary(owner)||!game.canUseGameplayItems(owner)
                ||game.items().magic().suppressed(owner)||!game.items().wands().projectileTarget(owner,victim,true))return;
        var nativeWeapon=source.getWeaponItem();
        var weapon=WeaponEnchantments.scopedWeapon(source,nativeWeapon==null?ItemStack.EMPTY:nativeWeapon);
        if(!matches(weapon))return;
        // Immobilise on contact, but let the spear's lunge pass through before the ice solidifies.
        if(game.items().frost().freezeDirect(victim,owner,20,13)&&victim instanceof ServerPlayer)
            game.items().mana().award(owner,ADVANCEMENT);
    }
}
