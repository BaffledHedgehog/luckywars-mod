package me.skywars2.game.match;

import me.skywars2.game.GameController;

/** Retire native raid owners so their client boss bars cannot survive into the lobby. */
public final class GameRaidCleanup {
    private GameRaidCleanup(){}
    public static void clear(GameController game){
        for(var level:game.levels()){
            if (!me.skywars2.game.match.rooms.RoomHost.privateLevel(game, level)) continue;
            var data=level.getRaids();var raids=((me.skywars2.mixin.arena.LobbyRaidCleanupMixin)data).skywars2$raids();
            if(raids.isEmpty())continue;
            for(var raid:java.util.List.copyOf(raids.values()))raid.stop();
            raids.clear();data.setDirty();
        }
    }
}
