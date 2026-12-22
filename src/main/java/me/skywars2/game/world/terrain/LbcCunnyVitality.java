package me.skywars2.game.world.terrain;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import me.skywars2.game.GameController;
import me.skywars2.game.effects.ItemEffectLevels;
import me.skywars2.game.entities.LbcDimensionItems;
import me.skywars2.game.match.checkpoints.MatchSpellCheckpoint;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/** XIII leases the existing mana boost; XV defers HP loss, never the accepted hit itself. */
public final class LbcCunnyVitality {
    private static final long TEN_MINUTES=Duration.ofMinutes(10).toNanos();
    public record BuffImage(long remaining,boolean mana,boolean saturation,MobEffectInstance previous,long previousTicks){
        public BuffImage{previous=previous==null?null:new MobEffectInstance(previous);}
        public BuffImage(long remaining,boolean mana,boolean saturation,MobEffectInstance previous){this(remaining,mana,saturation,previous,previous==null?0:previous.getDuration());}
    }
    public record DebtImage(double amount,long cooldown,DamageSource source){}
    public record State(Map<UUID,BuffImage> buffs,Map<UUID,DebtImage> debts){
        public State{buffs=Map.copyOf(buffs);debts=Map.copyOf(debts);}
    }
    private static final class Buff {
        long until,previousUntil;boolean mana=true,saturation;MobEffectInstance previous;
    }
    private static final class Debt {
        CunnyDamageBudget budget=new CunnyDamageBudget();DamageSource source;
    }
    private final GameController game;
    private final LongSupplier nanos;
    private final Map<UUID,Buff> buffs=new HashMap<>();
    private final Map<UUID,Debt> debts=new HashMap<>();
    public LbcCunnyVitality(GameController game){this(game,System::nanoTime);}
    public LbcCunnyVitality(GameController game,LongSupplier nanos){this.game=game;this.nanos=nanos;}
    public boolean drain(ServerPlayer owner){
        for(var player:game.server().getPlayerList().getPlayers())if(player!=owner){
            game.items().mana().set(player,0);
            player.getFoodData().setFoodLevel(0);player.getFoodData().setSaturation(0);
        }
        long now=nanos.getAsLong();var old=buffs.get(owner.getUUID());if(old!=null&&old.until<=now)old=null;
        var buff=new Buff();buff.until=now+TEN_MINUTES;
        buff.previous=old!=null?old.previous:owner.getEffect(MobEffects.SATURATION)==null?null:new MobEffectInstance(owner.getEffect(MobEffects.SATURATION));
        buff.previousUntil=old!=null?old.previousUntil:buff.previous==null?0:buff.previous.isInfiniteDuration()?Long.MAX_VALUE:(long)game.server().getTickCount()+buff.previous.getDuration();
        buff.saturation=old!=null?old.saturation:buff.previous==null||!buff.previous.isInfiniteDuration()||buff.previous.getAmplifier()!=0;
        buffs.put(owner.getUUID(),buff);
        // Ambient distinguishes this timed lease from permanent Saturation granted by other items.
        owner.addEffect(ItemEffectLevels.create(MobEffects.SATURATION,-1,0,true,false,true),owner);
        if(game.items().magic().rejectCustomEffect(owner))buff.mana=false;
        return true;
    }
    public int manaBoostTicks(ServerPlayer player){
        var buff=buffs.get(player.getUUID());if(buff==null||!buff.mana)return 0;
        long left=buff.until-nanos.getAsLong();return left<=0?0:(int)Math.min(Integer.MAX_VALUE,(left+49_999_999L)/50_000_000L);
    }
    public boolean saturationActive(ServerPlayer player){var buff=buffs.get(player.getUUID());return buff!=null&&buff.saturation&&buff.until>nanos.getAsLong();}
    public boolean ownsSaturation(ServerPlayer player){var buff=buffs.get(player.getUUID());var effect=player.getEffect(MobEffects.SATURATION);return buff!=null&&buff.saturation&&effect!=null&&effect.getAmplifier()==0&&effect.isInfiniteDuration()&&effect.isAmbient();}
    public void clearManaBoost(ServerPlayer player){var buff=buffs.get(player.getUUID());if(buff!=null)buff.mana=false;}
    public boolean masochist(ServerPlayer player){return debts.containsKey(player.getUUID());}
    public boolean activate(ServerPlayer player){debts.computeIfAbsent(player.getUUID(),ignored->new Debt());return true;}
    public double pending(ServerPlayer player){var debt=debts.get(player.getUUID());return debt==null?0:debt.budget.pending();}
    public float damage(ServerPlayer player,DamageSource source,float amount){
        // Environmental/administrative lethal damage is never deferred. Keep
        // both the existing debt and its original payment source unchanged.
        if(source.is(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD)
                ||source.is(net.minecraft.world.damagesource.DamageTypes.OUTSIDE_BORDER)
                ||source.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL))return amount;
        var debt=debts.get(player.getUUID());
        if(debt==null||!game.playing()||!LbcDimensionItems.ordinary(player)||!player.isAlive())return amount;
        if(!(amount>0)||!Float.isFinite(amount))return amount;
        debt.source=source;return debt.budget.accept(amount,game.server().getTickCount());
    }
    public void tickRealTime(){
        long now=nanos.getAsLong();
        for(var entry:Map.copyOf(buffs).entrySet())if(now>=entry.getValue().until){
            var player=game.server().getPlayerList().getPlayer(entry.getKey());
            if(player!=null)restoreSaturation(player,entry.getValue());
            // Retain the expired lease until round cleanup: time-stop/checkpoint snapshots can
            // re-publish its old native effect. A subsequent tick must retire that copy too.
        }
    }
    private void restoreSaturation(ServerPlayer player,Buff buff){
        var current=player.getEffect(MobEffects.SATURATION);
        if(buff.saturation&&current!=null&&current.getAmplifier()==0&&current.isInfiniteDuration()&&current.isAmbient()){
            player.removeEffect(MobEffects.SATURATION);
            long remaining=buff.previousUntil-game.server().getTickCount();
            if(buff.previous!=null&&(buff.previous.isInfiniteDuration()||remaining>0))
                player.addEffect(new MobEffectInstance(buff.previous.getEffect(),buff.previous.isInfiniteDuration()?-1:(int)Math.min(Integer.MAX_VALUE,remaining),
                        buff.previous.getAmplifier(),buff.previous.isAmbient(),buff.previous.isVisible(),buff.previous.showIcon()));
        }
    }
    public void tickDamage(){
        for(var entry:Map.copyOf(debts).entrySet()){
            var player=game.server().getPlayerList().getPlayer(entry.getKey());
            if(player==null||!player.isAlive()||game.isObserver(player)||!LbcDimensionItems.ordinary(player)
                    ||game.items().actionsBlocked(player)||!game.allowDamage(player))continue;
            var debt=entry.getValue();float paid=debt.budget.take(game.server().getTickCount());
            if(paid<=0)continue;
            player.setHealth(Math.max(0,player.getHealth()-paid));
            if(player.getHealth()<=0){
                me.skywars2.game.combat.LbcAcceptedHits.finished(player);
                var source=debt.source==null?player.level().damageSources().generic():debt.source;
                if(net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DEATH.invoker().allowDeath(player,source,paid)
                        &&!((me.skywars2.mixin.combat.BlackHoleDeathProtectionAccess)player).skywars2$protectFromHole(source))player.die(source);
                if(!player.isAlive())debt.budget=new CunnyDamageBudget();
            }
        }
    }
    public void forget(ServerPlayer player){
        var buff=buffs.remove(player.getUUID());if(buff!=null)restoreSaturation(player,buff);
        var debt=debts.get(player.getUUID());if(debt!=null){debt.budget=new CunnyDamageBudget();debt.source=null;}
    }
    public void stop(){for(var player:game.server().getPlayerList().getPlayers())forget(player);buffs.clear();debts.clear();}
    public State state(){
        long now=nanos.getAsLong(),tick=game.server().getTickCount();var savedBuffs=new HashMap<UUID,BuffImage>();var savedDebts=new HashMap<UUID,DebtImage>();
        buffs.forEach((id,b)->savedBuffs.put(id,new BuffImage(Math.max(0,b.until-now),b.mana,b.saturation,b.previous,b.previousUntil==Long.MAX_VALUE?Long.MAX_VALUE:Math.max(0,b.previousUntil-tick))));
        debts.forEach((id,d)->savedDebts.put(id,new DebtImage(d.budget.pending(),Math.max(0,d.budget.nextPayment()-tick),d.source)));
        return new State(savedBuffs,savedDebts);
    }
    public void restore(State state){
        buffs.clear();debts.clear();long now=nanos.getAsLong(),tick=game.server().getTickCount();
        state.buffs.forEach((id,b)->{var buff=new Buff();buff.until=now+b.remaining;buff.mana=b.mana;buff.saturation=b.saturation;buff.previous=b.previous==null?null:new MobEffectInstance(b.previous);buff.previousUntil=b.previousTicks==Long.MAX_VALUE?Long.MAX_VALUE:tick+b.previousTicks;buffs.put(id,buff);});
        state.debts.forEach((id,d)->{var debt=new Debt();debt.budget=new CunnyDamageBudget(d.amount,tick+d.cooldown);debt.source=d.source;debts.put(id,debt);});
    }
    public void registerLinks(MatchSpellCheckpoint.Links links){for(var debt:debts.values())if(debt.source!=null)links.damage(debt.source);}
}
