package me.skywars2.game;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import me.skywars2.SkyWars2;
import me.skywars2.game.combat.LbcDamage;
import me.skywars2.game.world.terrain.LbcCunny;
import me.skywars2.game.world.terrain.LbcCunnyItems;
import me.skywars2.game.world.terrain.LbcCunnyVitality;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;

/** Native HP writes, existing accepted-hit callbacks, monotonic deadlines and item prototypes. */
public final class CunnyVitalityChecks {
    private static Scene running;
    private static boolean listening;
    private static int received;
    private CunnyVitalityChecks(){}
    public static void run(GameController game){
        require(running==null,"exclusive fixture");
        if(!listening){listening=true;ServerLivingEntityEvents.AFTER_DAMAGE.register((victim,source,base,taken,blocked)->{
            if(running!=null&&victim==running.base.owner&&!blocked)received++;
        });}
        var scene=new Scene(game);running=scene;
        try{scene.start();}catch(Throwable failure){running=null;scene.close();throw failure;}
    }
    public static void tick(GameController game){
        var scene=running;if(scene==null)return;
        try{if(!scene.step())return;running=null;scene.close();SkyWars2.LOGGER.info("[check] PASS cunny-vitality (native XIII/XV, real-minute expiry, existing +50% mana boost, accepted hits and deferred HP without repeated triggers)");}
        catch(Throwable failure){running=null;scene.close();SkyWars2.LOGGER.error("[check] FAIL cunny-vitality",failure);}
    }
    private static final class Scene implements AutoCloseable{
        final GameController game;final WoolBucketChecks.Fixture base;final LbcCunny service;final LbcCunny.State original;
        int started,stage,damageTick,lastPayment,payments;float lastHealth;LbcCunnyVitality.State debt;
        Scene(GameController game){this.game=game;base=new WoolBucketChecks.Fixture(game,false);service=game.items().cunny();original=service.state();}
        void expectHud(String amount){
            game.items().refreshHud(base.owner);
            var rows=new java.util.ArrayList<net.minecraft.network.chat.Component>();
            for(var packet:base.client.packets())hudRows(packet,rows);
            require(!rows.isEmpty(),"native actionbar packet emitted");
            var row=rows.getLast();String text=row.getString();
            require(text.contains("\uE100")||text.contains("\uE132"),"existing mana HUD remains in the same row");
            if(amount==null){require(!text.contains("\uE177"),"empty XV buffer has no icon or number");return;}
            require(text.contains("\uE177 "+amount),"actual actionbar carries current buffer "+amount);
            final boolean[] glyph={false},number={false};
            row.visit((style,value)->{
                if(value.contains("\uE177")){
                    require(style.getFont().equals(net.minecraft.network.chat.FontDescription.DEFAULT),"buffer icon uses the existing default font");
                    require(style.getColor()!=null&&style.getColor().getValue()==me.skywars2.game.gui.hud.LbcHudIcons.COLOR,"buffer icon keeps HUD no-shadow marker");glyph[0]=true;
                }
                if(value.equals(amount)&&style.getColor()!=null&&style.getColor().getValue()==0xFF5555)number[0]=true;
                return java.util.Optional.<Object>empty();
            },net.minecraft.network.chat.Style.EMPTY);
            require(glyph[0]&&number[0],"icon font and red normal-text number survive shared HUD normalization");
        }
        void bypassDamage(){
            int callbacks=received;float health=base.owner.getHealth();
            var debtBefore=service.vitality().state().debts().get(base.owner.getUUID());
            for(var type:java.util.List.of(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD,
                    net.minecraft.world.damagesource.DamageTypes.OUTSIDE_BORDER,net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL)){
                var source=base.level.damageSources().source(type);
                base.owner.setInvulnerableTime(0);base.owner.damageCooldownTime=0;
                require(base.owner.hurtServer(base.level,source,2)&&base.owner.getHealth()==health-2,"native void/border/kill damage bypasses XV cap immediately: "+type);
                require(service.vitality().state().debts().get(base.owner.getUUID()).equals(debtBefore),"bypass hit cannot change existing debt, next payment or retained source");
                base.owner.setHealth(health);
                require(LbcDamage.removeHealth(base.owner,3,source)&&base.owner.getHealth()==health-3,"raw HP path also bypasses XV: "+type);
                require(service.vitality().state().debts().get(base.owner.getUUID()).equals(debtBefore),"raw bypass preserves the existing buffer");
                base.owner.setHealth(health);
                require(service.vitality().damage(base.owner,source,Float.MAX_VALUE)==Float.MAX_VALUE,"lethal bypass amount is returned intact instead of entering the buffer");
            }
            received=callbacks;expectHud("19");
        }
        void use(int variant){
            var stack=new ItemStack(LbcCunnyItems.SLABS.get(variant),2);base.owner.setItemInHand(InteractionHand.MAIN_HAND,stack);
            require(base.owner.gameMode.useItem(base.owner,base.level,stack,InteractionHand.MAIN_HAND).consumesAction()&&stack.getCount()==1,"actual native slab use and one-item debit");
        }
        void start(){
            base.prepareParticipants();expectHud(null);started=game.server().getTickCount();var mana=game.items().mana();
            mana.maximum(base.owner,1500);mana.set(base.owner,1200);mana.baseRegen(base.owner,20);mana.boost(base.owner,0);
            mana.maximum(base.other,3100);mana.set(base.other,700);mana.baseRegen(base.other,40);
            base.owner.getFoodData().setFoodLevel(7);base.owner.getFoodData().setSaturation(2);
            base.other.getFoodData().setFoodLevel(19);base.other.getFoodData().setSaturation(11);
            use(13);
            require(mana.get(base.owner)==1200&&mana.get(base.other)==0,"only other players lose current mana");
            require(mana.maximum(base.other)==3100&&mana.baseRegen(base.other)==40,"maximum mana and base regeneration stay intact");
            require(base.other.getFoodData().getFoodLevel()==0&&base.other.getFoodData().getSaturationLevel()==0,"other players lose both hunger and saturation");
            require(base.owner.getFoodData().getFoodLevel()==7&&base.owner.getFoodData().getSaturationLevel()==2,"owner's hunger is not drained");
            var effect=base.owner.getEffect(MobEffects.SATURATION);require(effect!=null&&effect.getAmplifier()==0,"native Saturation I");
            require(mana.boost(base.owner)>11900,"existing mana boost has ten real minutes remaining");
            mana.tickPlayer(base.owner);require(mana.regeneration(base.owner)==30,"existing mana boost applies exactly +50%");
            var state=service.vitality().state();var buff=state.buffs().get(base.owner.getUUID());
            require(buff.remaining()>599_000_000_000L&&buff.remaining()<=600_000_000_000L,"deadline measured in monotonic real minutes");
            var shortBuff=new LbcCunnyVitality.BuffImage(100_000_000L,buff.mana(),buff.saturation(),buff.previous(),buff.previousTicks());
            service.vitality().restore(new LbcCunnyVitality.State(Map.of(base.owner.getUUID(),shortBuff),state.debts()));
            mana.boost(base.owner,40); // Independent ordinary potion must survive the XIII lease expiry.
        }
        boolean step(){
            int now=game.server().getTickCount();require(now-started<150,"bounded native scenario");
            if(stage==0){
                if(service.vitality().manaBoostTicks(base.owner)>0)return false;
                // The 100ms fixture lease can expire after the game tick but before
                // this end-tick check on a cold JVM; run the normal expiry sweep.
                service.vitality().tickRealTime();
                require(!base.owner.hasEffect(MobEffects.SATURATION)&&game.items().mana().boost(base.owner)>0,"real lease expires without deleting an independent ordinary mana boost");
                game.items().mana().boost(base.owner,0);
                var clock=new AtomicLong();var real=new LbcCunnyVitality(game,clock::get);real.drain(base.owner);
                var frozenSaturation=new net.minecraft.world.effect.MobEffectInstance(base.owner.getEffect(MobEffects.SATURATION));
                for(int i=0;i<20000;i++)require(real.manaBoostTicks(base.owner)==12000,"native tick count cannot consume a real-minute lease");
                clock.set(599_999_999_999L);require(real.manaBoostTicks(base.owner)>0,"buff survives until the real deadline");
                clock.set(600_000_000_000L);real.tickRealTime();require(real.manaBoostTicks(base.owner)==0&&!base.owner.hasEffect(MobEffects.SATURATION),"both real-time buffs expire at ten minutes");
                base.owner.addEffect(frozenSaturation);real.tickRealTime();require(!base.owner.hasEffect(MobEffects.SATURATION),"an old frozen native effect cannot resurrect the expired real-time buff");
                base.owner.addEffect(me.skywars2.game.effects.ItemEffectLevels.create(MobEffects.SATURATION,-1,0));real.tickRealTime();
                require(base.owner.hasEffect(MobEffects.SATURATION),"independent permanent Saturation is preserved");base.owner.removeEffect(MobEffects.SATURATION);
                use(15);expectHud(null);base.owner.setHealth(20);base.owner.setAbsorptionAmount(0);received=0;
                var source=base.level.damageSources().playerAttack(base.other);
                base.owner.setInvulnerableTime(0);base.owner.damageCooldownTime=0;
                require(base.owner.hurtServer(base.level,source,7),"first native hit accepted");
                require(base.owner.getHealth()==19&&service.vitality().pending(base.owner)==6,"first damage capped, remainder retained");
                base.owner.setInvulnerableTime(0);base.owner.damageCooldownTime=0;
                require(base.owner.hurtServer(base.level,source,5),"fully buffered native hit still accepted");
                require(base.owner.getHealth()==19&&service.vitality().pending(base.owner)==11&&received==2,"all original native hit callbacks remain");
                base.owner.addEffect(me.skywars2.game.effects.ItemEffectLevels.create(MobEffects.ABSORPTION,200,0));base.owner.setAbsorptionAmount(4);
                base.owner.setInvulnerableTime(0);base.owner.damageCooldownTime=0;
                require(base.owner.hurtServer(base.level,source,6)&&base.owner.getAbsorptionAmount()==0&&service.vitality().pending(base.owner)==13,"absorption is applied before buffering the remaining HP damage");
                require(LbcDamage.removeHealth(base.owner,3,source)&&base.owner.getHealth()==19&&service.vitality().pending(base.owner)==16,"shared direct HP damage is buffered and remains accepted");
                require(me.skywars2.game.effects.BlackHoleDamage.apply(game,base.owner,source,3)&&base.owner.getHealth()==19&&service.vitality().pending(base.owner)==19&&received==4,"black-hole direct HP path retains its accepted hit and uses the same buffer");
                expectHud("19");
                bypassDamage();
                var displayState=service.vitality().state();var image=displayState.debts().get(base.owner.getUUID());
                var fraction=new java.util.HashMap<>(displayState.debts());fraction.put(base.owner.getUUID(),new LbcCunnyVitality.DebtImage(19.375,image.cooldown(),image.source()));
                service.vitality().restore(new LbcCunnyVitality.State(displayState.buffs(),fraction));expectHud("19.38");
                service.vitality().restore(displayState);expectHud("19");
                double before=service.vitality().pending(base.owner);use(15);require(service.vitality().pending(base.owner)==before,"reactivation cannot erase pending damage");
                debt=service.vitality().state();damageTick=now;lastPayment=now;lastHealth=19;stage=1;return false;
            }
            require(received==4,"periodic direct HP payments do not replay hit callbacks");
            if(stage==2){
                if(!base.owner.getOffhandItem().isEmpty())return false;
                require(base.owner.isAlive()&&base.owner.getHealth()>0&&service.vitality().pending(base.owner)==18,
                        "lethal buffered payment respects the native totem without generating another hit");
                service.vitality().forget(base.owner);require(service.vitality().masochist(base.owner)&&service.vitality().pending(base.owner)==0,"ability survives life reset until round end, dead life's debt cleared");
                expectHud(null);service.vitality().stop();require(!service.vitality().masochist(base.owner),"round cleanup removes the ability");expectHud(null);
                return true;
            }
            float health=base.owner.getHealth();
            if(health!=lastHealth){
                require(now-lastPayment>=10&&lastHealth-health==1,"no more than one HP every ten ticks");
                lastPayment=now;lastHealth=health;payments++;
            }
            if(payments<3)return false;
            require(service.vitality().pending(base.owner)==16,"buffer accounts for every payment");expectHud("16");
            service.vitality().restore(debt);require(service.vitality().pending(base.owner)==19,"typed checkpoint restores the pending damage");
            base.owner.setHealth(.5f);base.owner.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(net.minecraft.world.item.Items.TOTEM_OF_UNDYING));stage=2;
            return false;
        }
        public void close(){
            service.vitality().stop();service.restore(original);base.close();
        }
    }
    private static void hudRows(net.minecraft.network.protocol.Packet<?> packet,java.util.List<net.minecraft.network.chat.Component> rows){
        if(packet instanceof net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket row)rows.add(row.text());
        else if(packet instanceof net.minecraft.network.protocol.game.ClientboundBundlePacket bundle)for(var child:bundle.subPackets())hudRows(child,rows);
    }
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("Cunny vitality: "+why);}
}
