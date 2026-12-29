package me.skywars2.game.match.checkpoints;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import me.skywars2.game.GameController;
import me.skywars2.game.items.loot.GameLuckyModifiers;
import me.skywars2.game.match.events.MatchEvents;
import me.skywars2.game.match.events.ZoneBarrier;
import me.skywars2.game.match.events.MatchEvents.Timeline;
import me.skywars2.game.players.teams.LbcTeamColors;
import me.skywars2.game.players.teams.LbcTeamColors.Checkpoint;
import me.skywars2.game.skills.witch.LbcWitchClaims;
import me.skywars2.game.skills.witch.LbcWitchClaims.Mode;
import me.skywars2.game.world.maps.MapManager;
import net.minecraft.world.level.GameType;

/** The explicit core phase of a full rewind; does not pretend to restore native player NBT. */
public final class MatchCoreCheckpoint {
    private final GameController game;
    private final GameController.Checkpoint core;
    private final MatchValueSnapshot config;
    private final MapManager.SpawnState mapSpawns;
    private final Map<UUID, MatchValueSnapshot> profiles;
    private final Map<String,Integer> unclaimedGifts;
    private final MatchScoreboardCheckpoint scoreboard;
    private final LbcTeamColors.Checkpoint teams;
    private final MatchEvents.Timeline events;
    private final GameLuckyModifiers.Checkpoint lucky;
    private final ZoneBarrier.Checkpoint zone;
    private final Map<LbcWitchClaims.Mode,UUID> authorities;
    private final Set<UUID> spectators;
    private final Map<UUID,GameType> online = new LinkedHashMap<>();

    public MatchCoreCheckpoint(GameController game) {
        this.game=game;core=game.checkpointCore();config=new MatchValueSnapshot(game.config());mapSpawns=game.maps().spawnState();
        profiles=game.players().checkpointProfiles();scoreboard=new MatchScoreboardCheckpoint(game.server());
        unclaimedGifts=game.items().newYear().giftCheckpoint();
        teams=game.teamColors().checkpoint();events=game.events().checkpointTimeline();
        lucky=game.luckyModifiers().checkpoint();zone=game.zoneBarrier().checkpoint();
        authorities=game.items().witchClaims().ownership();spectators=game.spectators().checkpointMembers();
        for(var player:game.server().getPlayerList().getPlayers())online.put(player.getUUID(),player.gameMode.getGameModeForPlayer());
    }

    /**
     * Full owner quarantines inputs; terrain restores before this phase, native bodies,
     * actor/ability state and camera attachment afterwards. Disk persistence is a final
     * commit step of that owner, not a side effect of each partial component.
     */
    public void restoreFrozen() { restoreFrozen(online.keySet(),spectators); }
    /** Replacement points also retain player images whose real body was offline at capture. */
    void restoreFrozen(Map<UUID,MatchPlayerCheckpoint> players) {
        var observers=new java.util.LinkedHashSet<UUID>();
        players.forEach((id,image)->{if(image.observer())observers.add(id);});
        restoreFrozen(players.keySet(),observers);
    }
    private void restoreFrozen(Set<UUID> roster,Set<UUID> observers) {
        game.validateCheckpoint(core);
        config.restore();game.players().restoreProfiles(profiles);scoreboard.restore(game.server());
        game.items().newYear().restoreGiftCheckpoint(unclaimedGifts);
        game.restoreCore(core);game.maps().restoreSpawnState(mapSpawns);game.teamColors().restore(teams);game.events().restoreTimeline(events);
        game.luckyModifiers().restore(lucky);game.items().witchClaims().restoreOwnership(authorities);
        game.spectators().restoreMembers(observers,roster);
        for(var player:game.server().getPlayerList().getPlayers()) {
            var mode=online.get(player.getUUID());if(mode!=null)player.setGameMode(mode);
        }
        game.zoneBarrier().restore(zone);
    }
}
