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
import me.skywars2.game.match.rooms.RoomHost;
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
        for(var player:game.roster())online.put(player.getUUID(),player.gameMode.getGameModeForPlayer());
        profiles=RoomHost.enabled()?game.players().checkpointProfiles(online.keySet()):game.players().checkpointProfiles();
        scoreboard=RoomHost.enabled()?new MatchScoreboardCheckpoint(game):new MatchScoreboardCheckpoint(game.server());
        unclaimedGifts=game.items().newYear().giftCheckpoint();
        teams=game.teamColors().checkpoint();events=game.events().checkpointTimeline();
        lucky=game.luckyModifiers().checkpoint();zone=game.zoneBarrier().checkpoint();
        authorities=game.items().witchClaims().ownership();spectators=game.spectators().checkpointMembers();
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
        config.restore();
        if(RoomHost.enabled()) {
            // Transfers reuse a ServerPlayer, its UUID and the persistent profile. Restoring a
            // captured profile after its owner left would rewind purchases in a different game.
            var members=new java.util.LinkedHashSet<>(online.keySet());
            members.removeIf(id -> game.member(id)==null);
            game.players().restoreProfiles(profiles,members);
            game.items().newYear().restoreGiftCheckpoint(unclaimedGifts,members);
        } else {
            game.players().restoreProfiles(profiles);
            game.items().newYear().restoreGiftCheckpoint(unclaimedGifts);
        }
        scoreboard.restore(game.server());
        game.restoreCore(core);game.maps().restoreSpawnState(mapSpawns);game.teamColors().restore(teams);game.events().restoreTimeline(events);
        game.luckyModifiers().restore(lucky);game.items().witchClaims().restoreOwnership(authorities);
        game.spectators().restoreMembers(observers,roster);
        for(var player:game.roster()) {
            var mode=online.get(player.getUUID());if(mode!=null)player.setGameMode(mode);
        }
        game.zoneBarrier().restore(zone);
    }

    /** An absent player's scoreboard row could be in use by the hub or a different match. */
    void restorePlayerScores(net.minecraft.server.level.ServerPlayer player) {
        if(RoomHost.enabled() && game.member(player.getUUID())==player)scoreboard.restoreMember(player);
    }
}
