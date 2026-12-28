package me.skywars2.game.skills.levelups;

import java.util.HashSet;
import me.skywars2.game.GameController;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.players.PlayerStore;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/** Ordinary levelup application/cleanup owns this layer, including its existing mana ledger. */
public final class SantofactEffects {
    private SantofactEffects() {}
    private static Identifier key(int slot, Santofact.Trait trait) {
        return Identifier.parse("skywars2:santofact/"+slot+"/"+trait.key());
    }
    public static int resourceAmount(double amount) {
        // Symmetric quantization preserves the exact positive/negative inversion.
        return (int)Math.copySign(Math.floor(Math.abs(amount)+.5),amount);
    }
    private static int multipliedDelta(int current, int added, double factor) {
        if(factor==1)return added;
        // Resolve all flat perks first. The ordinary ledger stores the final
        // delta so removing an item never divides by a zero multiplier.
        return Math.subtractExact(resourceAmount(((double)current+added)*factor),current);
    }
    public static void apply(GameController game, ServerPlayer player, PlayerStore.Profile profile,
                             int limit, boolean enabled, boolean suppressMana) {
        if(!enabled)return;
        var unique=new HashSet<String>();
        int mana=0, maximum=0, regeneration=0;
        double healthRegen=0;
        double maximumFactor=1, regenerationFactor=1;
        for(int slot=0;slot<Math.min(Math.max(0,limit),profile.levelups.length);slot++) {
            String id=profile.santofactSlots[slot];
            if(profile.levelups[slot]!=0 || id==null || !unique.add(id))continue;
            var drop=NewYearDrops.find(profile,id);
            if(drop==null || !NewYearDrops.ARTIFACT.equals(drop.kind()))continue;
            var artifact=drop.artifact();
            for(var effect:artifact.effects()) {
                var trait=effect.trait();
                double value=artifact.amount(effect);
                if(!trait.resource().isEmpty()) {
                    if(trait.resource().equals("health_regeneration")) {
                        healthRegen+=value;
                        continue;
                    }
                    // Nulla's established rule remains final for all initial resource bonuses.
                    if(suppressMana)continue;
                    if(trait.operation().equals("add_multiplied_total")) {
                        switch(trait.resource()) {
                            case "maximum" -> maximumFactor*=1+value;
                            case "regeneration" -> regenerationFactor*=1+value;
                            default -> throw new IllegalStateException("Unknown multiplier resource");
                        }
                        continue;
                    }
                    int amount=resourceAmount(value);
                    switch(trait.resource()) {
                        // Pre-rebalance items carry their original initial mana in the snapshot.
                        case "mana" -> mana=Math.addExact(mana,amount);
                        case "maximum" -> maximum=Math.addExact(maximum,amount);
                        case "regeneration" -> regeneration=Math.addExact(regeneration,amount);
                        default -> throw new IllegalStateException("Unknown artifact resource");
                    }
                    continue;
                }
                var holder=BuiltInRegistries.ATTRIBUTE.get(Identifier.parse(trait.attribute())).orElseThrow();
                var attribute=player.getAttribute(holder);if(attribute==null)continue;
                var operation=switch(trait.operation()) {
                    case "add_value" -> AttributeModifier.Operation.ADD_VALUE;
                    case "add_multiplied_base" -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
                    case "add_multiplied_total" -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
                    default -> throw new IllegalStateException("Unknown artifact operation");
                };
                var key=key(slot,trait);attribute.removeModifier(key);
                attribute.addTransientModifier(new AttributeModifier(key,value,operation));
            }
        }
        game.lbc().resolvedLevelups().healthRegen(player,healthRegen);
        var resources=game.items().mana();
        if(maximumFactor!=1)maximum=multipliedDelta(resources.maximum(player),maximum,maximumFactor);
        if(regenerationFactor!=1)regeneration=multipliedDelta(resources.baseRegen(player),regeneration,regenerationFactor);
        if(mana!=0||maximum!=0||regeneration!=0)
            LbcManaLevelups.contribute(game,player,new LbcManaLevelups.Values(mana,maximum,regeneration));
    }
    public static void clear(ServerPlayer player) {
        for(var trait:Santofact.traits()) {
            if(!trait.resource().isEmpty())continue;
            var holder=BuiltInRegistries.ATTRIBUTE.get(Identifier.parse(trait.attribute()));
            if(holder.isEmpty())continue;
            var attribute=player.getAttribute(holder.get());if(attribute==null)continue;
            for(int slot=0;slot<12;slot++)attribute.removeModifier(key(slot,trait));
        }
    }
}
