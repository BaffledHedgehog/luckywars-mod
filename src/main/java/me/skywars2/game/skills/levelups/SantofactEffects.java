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
    public static void apply(GameController game, ServerPlayer player, PlayerStore.Profile profile,
                             int limit, boolean enabled, boolean suppressMana) {
        if(!enabled)return;
        var unique=new HashSet<String>();
        int mana=0, maximum=0, regeneration=0;
        for(int slot=0;slot<Math.min(Math.max(0,limit),profile.levelups.length);slot++) {
            String id=profile.santofactSlots[slot];
            if(profile.levelups[slot]!=0 || id==null || !unique.add(id))continue;
            var drop=NewYearDrops.find(profile,id);
            if(drop==null || !NewYearDrops.ARTIFACT.equals(drop.kind()))continue;
            for(var effect:drop.artifact().effects()) {
                var trait=effect.trait();
                if(!trait.resource().isEmpty()) {
                    // Nulla's established rule remains final for all initial resource bonuses.
                    if(suppressMana)continue;
                    int amount=resourceAmount(effect.amount());
                    switch(trait.resource()) {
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
                attribute.addTransientModifier(new AttributeModifier(key,effect.amount(),operation));
            }
        }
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
