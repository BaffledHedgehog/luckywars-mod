package me.skywars2.game.match.rooms;

import java.util.List;
import net.minecraft.server.level.ServerPlayer;

public interface RoomNavigation {
    boolean hub();
    List<RoomDirectory.Listing> listings();
    void transfer(ServerPlayer player, int room);

    default void quick(ServerPlayer player) {
        if (hub()) transfer(player, RoomDirectory.QUICK_DESTINATION);
    }
}
