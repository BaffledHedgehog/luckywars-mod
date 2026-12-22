package me.skywars2.game;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import me.skywars2.SkyWars2;
import me.skywars2.game.effects.EffectLayers;
import me.skywars2.game.effects.OwnedEffectLayers;
import me.skywars2.game.effects.magic.LbcMana;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Items;

/** Native callback ordering, real mana source, wire codec and spectator-only HUD projection. */
public final class NativeRaidOmenPacketChecks {
    private NativeRaidOmenPacketChecks() {}
    private static void require(boolean value,String why) {
        if(!value)throw new IllegalStateException("Raid Omen packets: "+why);
    }
    private static final class Recording extends Connection {
        final ServerPlayer player;
        final List<Packet<?>> packets=new ArrayList<>();
        Recording(ServerPlayer player){super(PacketFlow.SERVERBOUND);this.player=player;}
        @Override public boolean isMemoryConnection(){return true;}
        @Override public boolean isConnected(){return true;}
        @Override public PacketListener getPacketListener(){return player.connection;}
        @Override public void send(Packet<?> packet,io.netty.channel.ChannelFutureListener listener,boolean flush){packets.add(packet);}
        @Override public void flushChannel(){}
    }
    private static final class Witness implements AutoCloseable {
        final ServerPlayer player;
        final ServerGamePacketListenerImpl previous;
        final Recording recording;
        Witness(GameController game,ServerPlayer player){
            this.player=player;previous=player.connection;recording=new Recording(player);
            player.connection=new ServerGamePacketListenerImpl(game.server(),recording,player,
                    new CommonListenerCookie(player.getGameProfile(),0,player.clientInformation(),false));
        }
        List<Packet<?>> raidPackets(){
            var result=new ArrayList<Packet<?>>();
            for(var packet:recording.packets)collect(packet,result);
            return result;
        }
        private void collect(Packet<?> packet,List<Packet<?>> result){
            if(packet instanceof ClientboundBundlePacket bundle){for(var child:bundle.subPackets())collect(child,result);}
            else if(packet instanceof ClientboundUpdateMobEffectPacket update&&update.getEntityId()==player.getId()
                    &&update.getEffect().is(MobEffects.RAID_OMEN))result.add(packet);
            else if(packet instanceof ClientboundRemoveMobEffectPacket remove&&remove.entityId()==player.getId()
                    &&remove.effect().is(MobEffects.RAID_OMEN))result.add(packet);
        }
        void clear(){recording.packets.clear();}
        Packet<?> last(){var packets=raidPackets();require(!packets.isEmpty(),"native self Raid notification observed");return packets.getLast();}
        MobEffectInstance clientEffectAfterTicks(int ticks){
            MobEffectInstance cached=null;
            for(var packet:raidPackets()){
                var raw=Unpooled.buffer();
                try{
                    var buffer=new RegistryFriendlyByteBuf(raw,player.registryAccess());
                    if(packet instanceof ClientboundUpdateMobEffectPacket update){
                        ClientboundUpdateMobEffectPacket.STREAM_CODEC.encode(buffer,update);
                        var decoded=ClientboundUpdateMobEffectPacket.STREAM_CODEC.decode(buffer);
                        cached=new MobEffectInstance(decoded.getEffect(),decoded.getEffectDurationTicks(),decoded.getEffectAmplifier(),
                                decoded.isEffectAmbient(),decoded.isEffectVisible(),decoded.effectShowsIcon());
                    }else if(packet instanceof ClientboundRemoveMobEffectPacket)cached=null;
                }finally{raw.release();}
            }
            // Vanilla clients tick duration but retain a zero-duration entry until REMOVE.
            for(int i=0;i<ticks&&cached!=null;i++)cached.tickClient();
            return cached;
        }
        @Override public void close(){player.connection=previous;previous.resetPosition();}
    }
    private static void removed(Witness witness,String context){
        require(witness.player.getEffect(MobEffects.RAID_OMEN)==null,context+": transport consumed server-side");
        require(witness.last() instanceof ClientboundRemoveMobEffectPacket,context+": final packet is REMOVE, never a resurrecting UPDATE");
        require(witness.clientEffectAfterTicks(40)==null,context+": wire-decoded client cache has no permanent 00:00 entry");
    }
    public static void run(GameController game){
        try(var fixture=new WoolBucketChecks.Fixture(game,false);
                var stats=new NativeMeleeChecks.NativeStats(fixture.owner,List.of(LbcMana.MANA_POTION))){
            fixture.prepareParticipants();
            var player=fixture.owner;
            player.clearRaidOmenPosition();
            try(var witness=new Witness(game,player)){
                game.items().mana().clearEffects(player);witness.clear();
                int before=game.items().mana().score(player,"effect_add_manamax").get();
                var source=fixture.loot("lbc:item_defs/skywars2/mana_potion__4005b410f6fd");
                player.setItemInHand(InteractionHand.MAIN_HAND,source);
                require(player.gameMode.useItem(player,fixture.level,source,InteractionHand.MAIN_HAND).consumesAction(),"authored native mana drink begins");
                var result=source.finishUsingItem(fixture.level,player);player.stopUsingItem();player.setItemInHand(InteractionHand.MAIN_HAND,result);
                require(result.is(Items.GLASS_BOTTLE)&&game.items().mana().score(player,"effect_add_manamax").get()==before+1,
                        "authored one-tick native mana dose transfers exactly once");
                removed(witness,"onEffectAdded real mana drink");

                game.items().mana().clearEffects(player);
                require(player.addEffect(new MobEffectInstance(MobEffects.RAID_OMEN,100,0),player),"existing native effect makes forceAddEffect enter onEffectUpdated");
                witness.clear();
                player.forceAddEffect(new MobEffectInstance(MobEffects.RAID_OMEN,1,17),player);
                require(game.items().mana().score(player,"effect_add_manamax").get()==1,"forced native update consumes one exact dose");
                removed(witness,"onEffectUpdated forced one-tick dose");

                witness.clear();
                var normal=new MobEffectInstance(MobEffects.RAID_OMEN,-1,2,true,false,false);
                require(player.addEffect(normal,player),"ordinary infinite Raid Omen admitted");
                require(player.getEffect(MobEffects.RAID_OMEN)==normal,"same active instance retained");
                require(witness.last() instanceof ClientboundUpdateMobEffectPacket update&&update.shouldBlend()
                        &&update.getEffectDurationTicks()==-1&&update.getEffectAmplifier()==2&&update.isEffectAmbient()
                        &&!update.isEffectVisible()&&!update.effectShowsIcon(),"same-instance native blend/infinite/hidden flags unchanged");
                require(witness.clientEffectAfterTicks(40).isInfiniteDuration(),"ordinary infinite client entry retained");
                player.removeEffect(MobEffects.RAID_OMEN);witness.clear();
                require(player.addEffect(new MobEffectInstance(MobEffects.RAID_OMEN,80,0),player)
                        &&player.addEffect(new MobEffectInstance(MobEffects.RAID_OMEN,1,1),player),"ordinary independent Raid layers admitted");
                var layered=player.getEffect(MobEffects.RAID_OMEN);
                require(((EffectLayers.Access)layered).skywars2$layerHidden()!=null,"weaker Raid layer survives stronger grant");
                witness.clear();
                require(layered.tickServer(fixture.level,player,()->((OwnedEffectLayers.UpdateAccess)player).skywars2$ownedUpdated(layered,true,null)),
                        "native countdown downgrades to a remaining hidden layer");
                require(player.getEffect(MobEffects.RAID_OMEN)==layered&&layered.getAmplifier()==0&&layered.getDuration()==79,
                        "hidden layer clock and active identity preserved");
                require(witness.last() instanceof ClientboundUpdateMobEffectPacket update&&!update.shouldBlend()
                        &&update.getEffectAmplifier()==0&&update.getEffectDurationTicks()==79,"downgrade sends the actual remaining native layer");

                witness.clear();
                var stale=new MobEffectInstance(MobEffects.RAID_OMEN,20,17);
                ((OwnedEffectLayers.UpdateAccess)player).skywars2$ownedUpdated(stale,false,null);
                require(witness.last() instanceof ClientboundUpdateMobEffectPacket update&&!update.shouldBlend()
                        &&update.getEffectAmplifier()==0&&update.getEffectDurationTicks()==79,"detached callback argument projects current layer without changing blend");

                player.removeEffect(MobEffects.RAID_OMEN);witness.clear();
                fixture.other.addEffect(new MobEffectInstance(MobEffects.RAID_OMEN,60,0),fixture.other);
                try{
                    game.spectators().enter(player);witness.clear();game.spectators().watch(player,fixture.other);
                    require(player.getEffect(MobEffects.RAID_OMEN)==null&&game.spectators().mirroredEffects(player)>0,
                            "real spectator HUD is packet-only");
                    require(witness.last() instanceof ClientboundUpdateMobEffectPacket&&witness.clientEffectAfterTicks(1)!=null,
                            "spectator Raid HUD update bypasses native callback reconciliation");
                    game.spectators().detach(player);
                    require(witness.last() instanceof ClientboundRemoveMobEffectPacket&&witness.clientEffectAfterTicks(80)==null,
                            "spectator detach removes its projected Raid HUD");
                }finally{game.spectators().remove(player);fixture.other.removeEffect(MobEffects.RAID_OMEN);}
            }
        }
        SkyWars2.LOGGER.info("[check] PASS raid-omen-packets (native one-tick mana drink/add and forced update, wire-decoded client cache, ordinary infinite/hidden flags, downgrade/replacement and actual spectator HUD attach/detach)");
    }
}
