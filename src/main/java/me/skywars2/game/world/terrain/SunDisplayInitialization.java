package me.skywars2.game.world.terrain;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.data.DisplayEntityData;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import me.skywars2.game.GameController;
import me.skywars2.game.entities.drones.LbcFpvDrone;
import me.skywars2.game.net.PlayerLatency;
import me.skywars2.mixin.effects.SignedEffectVisualMixin;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Initializes a distant vanilla Display before its unloaded client chunk stops ticking it. */
public final class SunDisplayInitialization {
    private static final double WARMUP_DISTANCE_SQUARED=16*16;
    private final GameController game;
    private final Map<Watch,Pending> pending=new HashMap<>();
    private boolean frozen;

    private record Watch(ServerGamePacketListenerImpl connection,SunElement element) {}
    private static final class Pending {
        final Watch watch;
        final ServerPlayer player;
        final byte readyFlags;
        final float readyViewRange;
        Vec3 anchor;
        int ping;
        boolean acknowledged;
        int clientTicks;
        Pending(Watch watch,ServerPlayer player,byte readyFlags,float readyViewRange,Vec3 anchor) {
            this.watch=watch;this.player=player;this.readyFlags=readyFlags;this.anchor=anchor;
            this.readyViewRange=readyViewRange;
        }
    }

    public SunDisplayInitialization(GameController game) {
        this.game=game;
        frozen=game.server().tickRateManager().isFrozen();
    }

    public ItemDisplayElement createElement(ServerLevel level,Vec3 center,ItemStack stack) {
        return new SunElement(level,center,stack);
    }

    /** Returns the holder with its one shared element already installed. */
    public ElementHolder createHolder(ServerLevel level,Vec3 center,ItemDisplayElement element) {
        if(!(element instanceof SunElement sun)||sun.level!=level||!sun.center.equals(center))
            throw new IllegalArgumentException("Sun initialization holder must own its matching element");
        var holder=new SunHolder(sun);
        holder.addElement(element);
        return holder;
    }

    public int pendingCount(){return pending.size();}

    private Vec3 camera(ServerPlayer player) {
        var drone=LbcFpvDrone.audioViewpoint(player);
        return drone!=null?drone:player.getCamera().getEyePosition();
    }

    private boolean current(Pending state) {
        var connection=state.watch.connection;
        return connection.isAcceptingMessages()&&connection.player==state.player
                &&state.player.connection==connection&&state.player.level()==state.watch.element.level
                &&game.server().getPlayerList().getPlayer(state.player.getUUID())==state.player;
    }

    private ClientboundSetEntityDataPacket presentation(SunElement element,byte flags,float viewRange) {
        return new ClientboundSetEntityDataPacket(element.getEntityId(),List.of(
                SynchedEntityData.DataValue.create(SignedEffectVisualMixin.Flags.flags(),flags),
                SynchedEntityData.DataValue.create(DisplayEntityData.VIEW_RANGE,viewRange)));
    }

    private ClientboundEntityPositionSyncPacket position(SunElement element,Vec3 position) {
        return new ClientboundEntityPositionSyncPacket(element.getEntityId(),PositionPath.of(position),0,0,false);
    }

    private void barrier(Pending state) {
        state.ping=PlayerLatency.nextProbeId();
        state.acknowledged=false;
        state.clientTicks=0;
        state.watch.connection.send(new ClientboundPingPacket(state.ping));
    }

    private void synchronizeFreeze() {
        boolean now=game.server().tickRateManager().isFrozen();
        if(frozen&&!now) {
            // A fresh ordered Ping follows the unfreeze packet. Old Pongs/end-ticks
            // cannot prove that the client has run an unfrozen entity tick.
            for(var state:List.copyOf(pending.values()))if(current(state))barrier(state);
        }
        frozen=now;
    }

    private boolean keepAnchor(Pending state) {
        Vec3 now=camera(state.player);
        if(now.distanceToSqr(state.anchor)<=WARMUP_DISTANCE_SQUARED)return true;
        state.anchor=now;
        // Keep the SAME hidden entity inside a loaded camera chunk while waiting.
        state.watch.connection.send(new ClientboundBundlePacket(List.of(position(state.watch.element,now))));
        barrier(state);
        return false;
    }

    /** Called on the game thread, and consumes only this connection's outstanding nonce. */
    public void pong(ServerGamePacketListenerImpl connection,int id) {
        synchronizeFreeze();
        for(var state:List.copyOf(pending.values())) {
            if(state.watch.connection!=connection||state.ping!=id)continue;
            if(!current(state)){pending.remove(state.watch);return;}
            if(!keepAnchor(state))return;
            if(!state.acknowledged){state.acknowledged=true;state.clientTicks=0;}
            return;
        }
    }

    /** Two ordered end-ticks after Pong include at least one full entity tick. */
    public void clientTickEnd(ServerPlayer player) {
        synchronizeFreeze();
        if(frozen)return;
        for(var state:List.copyOf(pending.values())) {
            if(state.player!=player)continue;
            if(!current(state)){pending.remove(state.watch);continue;}
            if(!keepAnchor(state)||!state.acknowledged)continue;
            if(++state.clientTicks<2)continue;
            var element=state.watch.element;
            state.watch.connection.send(new ClientboundBundlePacket(List.of(
                    position(element,element.center),presentation(element,state.readyFlags,state.readyViewRange))));
            pending.remove(state.watch);
        }
    }

    public void tick() {
        synchronizeFreeze();
        for(var state:List.copyOf(pending.values())) {
            if(!current(state)){pending.remove(state.watch);continue;}
            keepAnchor(state);
        }
    }

    public void stop(){pending.clear();frozen=game.server().tickRateManager().isFrozen();}

    private final class SunHolder extends ElementHolder {
        private final SunElement element;
        SunHolder(SunElement element){this.element=element;}
        @Override public boolean startWatching(ServerGamePacketListenerImpl connection) {
            boolean started=super.startWatching(connection);
            // super has FINISHED its game bundle. Common Ping must follow it,
            // never be emitted from startWatchingExtraPackets before that flush.
            if(started) {
                var state=pending.get(new Watch(connection,element));
                if(state!=null)barrier(state);
            }
            return started;
        }
    }

    private final class SunElement extends ItemDisplayElement {
        final ServerLevel level;
        final Vec3 center;
        SunElement(ServerLevel level,Vec3 center,ItemStack stack) {
            super(stack);this.level=level;this.center=center;
        }
        @Override public void startWatching(ServerPlayer player,Consumer<Packet<ClientGamePacketListener>> receiver) {
            Vec3 anchor=camera(player);
            if(anchor.distanceToSqr(center)<=WARMUP_DISTANCE_SQUARED) {
                super.startWatching(player,receiver);
                return;
            }
            var packets=new ArrayList<Packet<ClientGamePacketListener>>();
            super.startWatching(player,packets::add);
            if(packets.stream().noneMatch(packet->packet instanceof ClientboundAddEntityPacket))return;
            var accessor=SignedEffectVisualMixin.Flags.flags();
            byte ready=syncedData.get(accessor);
            byte hidden=(byte)((ready|0x20)&~0x40);
            var watch=new Watch(player.connection,this);
            pending.put(watch,new Pending(watch,player,ready,getViewRange(),anchor));
            for(var packet:packets) {
                if(packet instanceof ClientboundAddEntityPacket spawn) {
                    receiver.accept(new ClientboundAddEntityPacket(spawn.getId(),spawn.getUUID(),anchor.x,anchor.y,anchor.z,
                            spawn.getXRot(),spawn.getYRot(),spawn.getType(),spawn.getData(),spawn.getMovement(),spawn.getYHeadRot()));
                } else if(packet instanceof ClientboundSetEntityDataPacket data) {
                    var entries=new ArrayList<SynchedEntityData.DataValue<?>>();
                    for(var entry:data.packedItems()) {
                        if(entry.id()==accessor.id())entries.add(SynchedEntityData.DataValue.create(accessor,hidden));
                        else if(entry.id()==DisplayEntityData.VIEW_RANGE.id())
                            entries.add(SynchedEntityData.DataValue.create(DisplayEntityData.VIEW_RANGE,0.0F));
                        else entries.add(entry);
                    }
                    receiver.accept(new ClientboundSetEntityDataPacket(data.id(),entries));
                } else receiver.accept(packet);
            }
            // Explicit even if the native default flag entry was omitted.
            // Invisible is not a model-render gate for vanilla DisplayRenderer.
            // Its live view-range gate is: zero hides the warmup without changing
            // cached item/TRS state, and MAX can be restored in an unticked chunk.
            receiver.accept(presentation(this,hidden,0.0F));
        }
        @Override public void stopWatching(ServerPlayer player,Consumer<Packet<ClientGamePacketListener>> receiver) {
            pending.remove(new Watch(player.connection,this));
            super.stopWatching(player,receiver);
        }
    }
}
