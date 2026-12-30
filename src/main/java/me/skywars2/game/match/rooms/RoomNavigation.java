package me.skywars2.game.match.rooms;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public interface RoomNavigation {
    boolean hub();
    List<RoomDirectory.Listing> listings();
    void transfer(ServerPlayer player, int room);

    default void quick(ServerPlayer player) {
        // Never navigate from the last rendered view. Someone may have filled the last seat.
        RoomDirectory.quick(listings()).ifPresentOrElse(room -> transfer(player, room),
                () -> player.sendSystemMessage(Component.translatable("skywars2.rooms.unavailable")));
    }
}
