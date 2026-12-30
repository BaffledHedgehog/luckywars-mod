package me.skywars2.mixin.arena;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.skywars2.game.match.rooms.RoomHost;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.saveddata.WeatherData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.BooleanSupplier;

@Mixin(ServerLevel.class)
public abstract class RoomScopeMixin {
    @WrapMethod(method = "tick")
    private void skywars2$tick(BooleanSupplier budget, Operation<Void> original) {
        if (!RoomHost.enabled()) original.call(budget);
        else RoomHost.tickWorld((ServerLevel)(Object)this, budget, () -> original.call(budget));
    }

    @Inject(method = "addEntity", at = @At("HEAD"))
    private void skywars2$sourceRoom(Entity actor, CallbackInfoReturnable<Boolean> result) {
        RoomHost.created(actor);
    }

    @WrapMethod(method = "tickNonPassenger")
    private void skywars2$tickActor(Entity actor, Operation<Void> original) {
        if (!RoomHost.enabled()) original.call(actor);
        else RoomHost.tickActor(actor, () -> original.call(actor));
    }

    @WrapMethod(method = "tickPassenger")
    private void skywars2$tickRider(Entity mount, Entity rider, Operation<Void> original) {
        if (!RoomHost.enabled()) original.call(mount, rider);
        else RoomHost.tickActor(rider, () -> original.call(mount, rider));
    }

    @Inject(method = "getGameRules", at = @At("HEAD"), cancellable = true)
    private void skywars2$rules(CallbackInfoReturnable<GameRules> result) {
        var rules = RoomHost.rules((ServerLevel)(Object)this);
        if (rules != null) result.setReturnValue(rules);
    }

    // Vanilla stores weather once per server and broadcasts the rain toggle
    // globally. Stopping a snowy match must not change weather in the others.
    @Inject(method = "getWeatherData", at = @At("HEAD"), cancellable = true)
    private void skywars2$weather(CallbackInfoReturnable<WeatherData> result) {
        var weather = RoomHost.weather((ServerLevel)(Object)this);
        if (weather != null) result.setReturnValue(weather);
    }

    @WrapOperation(method = "advanceWeatherCycle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastAll(Lnet/minecraft/network/protocol/Packet;)V"))
    private void skywars2$rain(PlayerList viewers, Packet<?> packet, Operation<Void> original) {
        if (RoomHost.enabled()) viewers.broadcastAll(packet, ((ServerLevel)(Object)this).dimension());
        else original.call(viewers, packet);
    }

    @Mixin(MinecraftServer.class)
    public static abstract class Weather {
        @WrapOperation(method = "setWeatherParameters", at = @At(value = "INVOKE",
                target = "Lnet/minecraft/server/MinecraftServer;getWeatherData()Lnet/minecraft/world/level/saveddata/WeatherData;"))
        private WeatherData skywars2$changeWeather(MinecraftServer server, Operation<WeatherData> original) {
            var weather = RoomHost.commandWeather();
            return weather == null ? original.call(server) : weather;
        }
    }

    // Only the server-thread dispatch is scoped. Netty never reads mutable match state.
    @Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
    public static abstract class Dispatch {
        @WrapOperation(method = "handle", at = @At(value = "INVOKE",
                target = "Lnet/minecraft/network/protocol/Packet;handle(Lnet/minecraft/network/PacketListener;)V"))
        private void skywars2$handle(Packet<?> packet, PacketListener listener, Operation<Void> original) {
            if (RoomHost.enabled() && listener instanceof ServerGamePacketListenerImpl play)
                RoomHost.packet(play.player, () -> original.call(packet, listener));
            else original.call(packet, listener);
        }
    }

    @Mixin(ServerGamePacketListenerImpl.class)
    public static abstract class Connection {
        // The signed and unsigned command callbacks run later on the server executor,
        // outside the packet dispatch scope. Resolve the current room at execution.
        @WrapMethod(method = "performUnsignedChatCommand")
        private void skywars2$command(String command, Operation<Void> original) {
            if (RoomHost.enabled()) RoomHost.packet(((ServerGamePacketListenerImpl)(Object)this).player,
                    () -> original.call(command));
            else original.call(command);
        }

        @WrapMethod(method = "performSignedChatCommand")
        private void skywars2$signed(net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket packet,
                                     net.minecraft.network.chat.LastSeenMessages seen, Operation<Void> original) {
            if (RoomHost.enabled()) RoomHost.packet(((ServerGamePacketListenerImpl)(Object)this).player,
                    () -> original.call(packet, seen));
            else original.call(packet, seen);
        }

        @WrapMethod(method = "tick")
        private void skywars2$connection(Operation<Void> original) {
            if (RoomHost.enabled()) RoomHost.packet(((ServerGamePacketListenerImpl)(Object)this).player, original::call);
            else original.call();
        }
    }
}
