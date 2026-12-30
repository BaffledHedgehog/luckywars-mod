package me.skywars2.game.match.checkpoints;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import me.skywars2.game.GameController;
import me.skywars2.game.match.rooms.RoomHost;
import me.skywars2.mixin.players.ScoreboardCheckpointAccess;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Score;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.ScoreboardSaveData;

/** Native codec value image plus original identity handles; no replacement scoreboard. */
public final class MatchScoreboardCheckpoint {
    private record PlayerImage(Object original, Map<Objective, Score> scores) { }
    private final ServerScoreboard board;
    private final Tag packed;
    private final Map<String, Objective> objectives;
    private final Map<String, PlayerTeam> teams;
    private final Map<String, PlayerImage> players = new LinkedHashMap<>();
    private final Set<Objective> tracked;
    private final RoomScores room;

    public MatchScoreboardCheckpoint(MinecraftServer server) {
        if (!server.isSameThread()) throw new IllegalStateException("Server thread required");
        room = null;
        board = server.getScoreboard();
        var access = (ScoreboardCheckpointAccess) board;
        var nativeServer = (ScoreboardCheckpointAccess.Server) board;
        var ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        packed = ScoreboardSaveData.Packed.CODEC.encodeStart(ops, nativeServer.skywars2$store()).getOrThrow().copy();
        objectives = new LinkedHashMap<>(access.skywars2$objectives());
        teams = new LinkedHashMap<>(access.skywars2$teams());
        tracked = Set.copyOf(nativeServer.skywars2$tracked());
        access.skywars2$players().forEach((name, info) -> players.put(name,
                new PlayerImage(info, new LinkedHashMap<>(((ScoreboardCheckpointAccess.Player) info).skywars2$scores()))));
    }

    MatchScoreboardCheckpoint(GameController game) {
        if (!game.server().isSameThread() || !RoomHost.enabled()) throw new IllegalStateException("Room checkpoint outside arena");
        board = game.server().getScoreboard();
        packed = null;
        objectives = Map.of();
        tracked = Set.of();
        teams = Map.of();
        room = new RoomScores(game, board);
    }

    void restoreMember(ServerPlayer player) {
        if (room != null) room.restorePlayer(player);
    }

    public void restore(MinecraftServer server) {
        if (!server.isSameThread() || server.getScoreboard() != board || !server.tickRateManager().isFrozen())
            throw new IllegalStateException("Restore the original scoreboard on a frozen server thread");
        if (room != null) {
            room.restore();
            return;
        }
        var ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        var values = ScoreboardSaveData.Packed.CODEC.parse(ops, packed.copy()).getOrThrow();
        var access = (ScoreboardCheckpointAccess) board;
        // Public native removals retire old client tracking and delete future entries.
        for (var slot : DisplaySlot.values()) board.setDisplayObjective(slot, null);
        for (var objective : List.copyOf(board.getObjectives())) board.removeObjective(objective);
        for (var owner : List.copyOf(board.getTrackedPlayers())) board.resetAllPlayerScores(owner);
        for (var team : List.copyOf(board.getPlayerTeams())) board.removePlayerTeam(team);
        access.skywars2$objectives().clear(); access.skywars2$criteria().clear(); access.skywars2$players().clear(); access.skywars2$teams().clear();

        for (var saved : values.objectives()) {
            var objective = objectives.get(saved.name());
            access.skywars2$objectives().put(saved.name(), objective);
            access.skywars2$criteria().computeIfAbsent(objective.getCriteria(), ignored -> new ArrayList<>()).add(objective);
            objective.setDisplayName(saved.displayName()); objective.setRenderType(saved.renderType());
            objective.setDisplayAutoUpdate(saved.displayAutoUpdate()); objective.setNumberFormat(saved.numberFormat().orElse(null));
            board.onObjectiveAdded(objective);
        }
        var scoreValues = new LinkedHashMap<String, Map<String, Score.Packed>>();
        for (var score : values.scores()) scoreValues.computeIfAbsent(score.owner(), ignored -> new LinkedHashMap<>()).put(score.objective(), score.score());
        for (var entry : players.entrySet()) {
            var image = entry.getValue();
            var nativeScores = ((ScoreboardCheckpointAccess.Player) image.original).skywars2$scores();
            nativeScores.clear(); nativeScores.putAll(image.scores);
            for (var score : image.scores.entrySet()) {
                var value = scoreValues.get(entry.getKey()).get(score.getKey().getName());
                score.getValue().value(value.value()); score.getValue().setLocked(value.locked());
                score.getValue().display(value.display().orElse(null)); score.getValue().numberFormat(value.numberFormat().orElse(null));
            }
            access.skywars2$players().put(entry.getKey(), image.original);
        }
        for (var saved : values.teams()) {
            var team = teams.get(saved.name());
            team.getPlayers().clear(); access.skywars2$teams().put(saved.name(), team);
            // Native setters publish MODIFY packets. Reintroduce the team first so
            // existing clients never receive modifications for an unknown team.
            board.onTeamAdded(team);
            saved.displayName().ifPresent(team::setDisplayName); team.setColor(saved.color());
            team.setAllowFriendlyFire(saved.allowFriendlyFire()); team.setSeeFriendlyInvisibles(saved.seeFriendlyInvisibles());
            team.setPlayerPrefix(saved.memberNamePrefix()); team.setPlayerSuffix(saved.memberNameSuffix());
            team.setNameTagVisibility(saved.nameTagVisibility()); team.setDeathMessageVisibility(saved.deathMessageVisibility());
            team.setCollisionRule(saved.collisionRule());
            for (var member : saved.players()) board.addPlayerToTeam(member, team);
        }
        values.displaySlots().forEach((slot, name) -> board.setDisplayObjective(slot, objectives.get(name)));
        var nativeServer = (ScoreboardCheckpointAccess.Server) board;
        for (var objective : tracked) if (!nativeServer.skywars2$tracked().contains(objective)) board.startTrackingObjective(objective);
    }

    /** A scoreboard belongs to the entire server. Restore only selected rows and memberships.
     * Global objectives, display slots, synthetic constants and other games' teams stay live. */
    private static final class RoomScores {
        private record Row(Object original, Map<Objective, Score> scores, Map<Objective, Score.Packed> values,
                           PlayerTeam team) {}

        private final GameController game;
        private final ServerScoreboard board;
        private final Map<UUID, String> players = new LinkedHashMap<>();
        private final Set<String> actors;
        private final Map<String, Row> rows = new LinkedHashMap<>();
        private final Map<PlayerTeam, PlayerTeam.Packed> ownTeams = new LinkedHashMap<>();

        RoomScores(GameController game, ServerScoreboard board) {
            this.game = game;
            this.board = board;
            actors = privateActors();
            for (var player : game.roster()) players.put(player.getUUID(), player.getScoreboardName());
            players.values().forEach(this::capture);
            actors.forEach(this::capture);
            for (int n=1; n<=32; n++) {
                var team = board.getPlayerTeam(game.teamColors().name(n));
                if (team != null) ownTeams.put(team, team.pack());
            }
            for (var team : game.teamColors().checkpoint().temporaryTeams()) ownTeams.put(team, team.pack());
        }

        private Set<String> privateActors() {
            var result = new LinkedHashSet<String>();
            for (var level : game.levels()) {
                if (!RoomHost.privateLevel(game, level)) continue;
                for (var actor : level.getAllEntities())
                    if (!(actor instanceof ServerPlayer)) result.add(actor.getScoreboardName());
            }
            return result;
        }

        private void capture(String name) {
            var info = ((ScoreboardCheckpointAccess) board).skywars2$players().get(name);
            var team = board.getPlayersTeam(name);
            if (info == null && team == null) return;
            Map<Objective, Score> scores = info == null ? Map.of() :
                    new LinkedHashMap<>(((ScoreboardCheckpointAccess.Player) info).skywars2$scores());
            var values = new LinkedHashMap<Objective, Score.Packed>();
            scores.forEach((objective, score) -> values.put(objective, score.pack()));
            rows.put(name, new Row(info, scores, values, team));
        }

        void restore() {
            var names = privateActors();
            names.addAll(actors);
            for (var player : game.roster()) {
                var name = players.get(player.getUUID());
                if (player.getScoreboardName().equals(name)) names.add(name);
            }
            ownTeams.forEach((team, saved) -> {
                var live = board.getPlayerTeam(saved.name());
                if (live != null && (live != team || !names.containsAll(live.getPlayers()))) return;
                if (live == null) {
                    team.getPlayers().clear();
                    ((ScoreboardCheckpointAccess) board).skywars2$teams().put(saved.name(), team);
                    board.onTeamAdded(team);
                }
                saved.displayName().ifPresent(team::setDisplayName);
                team.setColor(saved.color());
                team.setAllowFriendlyFire(saved.allowFriendlyFire());
                team.setSeeFriendlyInvisibles(saved.seeFriendlyInvisibles());
                team.setPlayerPrefix(saved.memberNamePrefix());
                team.setPlayerSuffix(saved.memberNameSuffix());
                team.setNameTagVisibility(saved.nameTagVisibility());
                team.setDeathMessageVisibility(saved.deathMessageVisibility());
                team.setCollisionRule(saved.collisionRule());
            });
            names.forEach(this::restoreRow);
        }

        void restorePlayer(ServerPlayer player) {
            var name = players.get(player.getUUID());
            if (player.getScoreboardName().equals(name)) restoreRow(name);
        }

        private void restoreRow(String name) {
            var row = rows.get(name);
            var access = (ScoreboardCheckpointAccess) board;
            var holder = ScoreHolder.forNameOnly(name);
            if (access.skywars2$players().containsKey(name)) board.resetAllPlayerScores(holder);
            var team = row == null ? null : row.team();
            if (team != null && board.getPlayerTeam(team.getName()) != team) team = null;
            if (board.getPlayersTeam(name) != team) {
                board.removePlayerFromTeam(name);
                if (team != null) board.addPlayerToTeam(name, team);
            }
            if (row == null || row.original() == null) return;
            // Holders cache ScoreAccess objects. Reinsert the captured score identities and
            // publish their restored values without ever unregistering a shared objective.
            var live = ((ScoreboardCheckpointAccess.Player) row.original()).skywars2$scores();
            live.clear();
            access.skywars2$players().put(name, row.original());
            row.scores().forEach((objective, score) -> {
                if (board.getObjective(objective.getName()) != objective) return;
                var value = row.values().get(objective);
                score.value(value.value());
                score.setLocked(value.locked());
                score.display(value.display().orElse(null));
                score.numberFormat(value.numberFormat().orElse(null));
                live.put(objective, score);
                ((ScoreboardCheckpointAccess.Server) board).skywars2$publishScore(holder, objective, score);
            });
        }
    }
}
