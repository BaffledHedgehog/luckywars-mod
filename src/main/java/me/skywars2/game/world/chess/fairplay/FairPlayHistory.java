package me.skywars2.game.world.chess.fairplay;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

final class FairPlayHistory {
    private static final int MAX_PLAYERS = 128;
    private static final int MAX_GAMES_PER_PLAYER = 6;
    private static final int MAX_DECISIONS_PER_GAME = 24;
    private static final int MIN_PLY_GAP = 6;
    private static final int MIN_GAME_DECISIONS = 4;
    private static final int MIN_REVIEW_GAMES = 3;
    private static final int MIN_REVIEW_DECISIONS = 18;
    private static final int MIN_HIGH_DECISIONS = 24;
    private static final int MIN_HIGH_GAME_DECISIONS = 6;

    private record Entry(String position, int ply, ChessFairPlay.Decision decision) {}
    private record Game(List<Entry> entries) {}
    private static final class Player {
        final LinkedHashMap<UUID, Game> games = new LinkedHashMap<>();
        boolean reported;
    }

    private final LinkedHashMap<UUID, Player> players = new LinkedHashMap<>(16, 0.75f, true);

    static ChessFairPlay.Decision decision(ChessFairPlay.MoveSample sample, UciStockfish.Search search) {
        if (search == null) {
            return null;
        }
        var shallow = search.shallow().variations();
        var previous = search.previous().variations();
        var deep = search.deep().variations();
        if (!eligibleScores(shallow) || !eligibleScores(previous) || !eligibleScores(deep)) {
            return null;
        }
        var first = deep.getFirst();
        var second = deep.get(1);
        var shallowFirst = shallow.getFirst();
        if (first.move().equals(shallowFirst.move()) || !first.move().equals(previous.getFirst().move())) {
            return null;
        }
        if (first.centipawns() - second.centipawns() < 35
                || previous.getFirst().centipawns() - previous.get(1).centipawns() < 25) {
            return null;
        }
        for (var variation : shallow) {
            if (variation.move().equals(first.move()) && shallowFirst.centipawns() - variation.centipawns() < 15) {
                return null;
            }
        }
        Integer loss = deep.stream().filter(variation -> variation.move().equals(sample.uciMove()))
                .map(variation -> first.centipawns() - variation.centipawns()).findFirst().orElse(null);
        return new ChessFairPlay.Decision(sample.gameId(), sample.fenBefore(), sample.uciMove(), first.move(),
                second.move(), shallowFirst.move(), search.engine(), search.shallow().depth(), search.deep().depth(),
                first.centipawns(), second.centipawns(), loss, sample.thinkNanos());
    }

    private static boolean eligibleScores(List<UciStockfish.Variation> variations) {
        var first = variations.getFirst();
        var second = variations.get(1);
        var third = variations.get(2);
        // Keep only sorted, competitive centipawn alternatives in all three iterations.
        return variations.stream().noneMatch(variation -> variation.mate() || variation.bounded()
                || Math.abs(variation.centipawns()) > 240)
                && first.centipawns() >= second.centipawns() && second.centipawns() >= third.centipawns();
    }

    boolean eligible(ChessFairPlay.MoveSample sample, String position, int ply) {
        Player player = players.get(sample.playerId());
        if (player == null) {
            return true;
        }
        Game game = player.games.get(sample.gameId());
        if (game != null && !game.entries().isEmpty()) {
            int lastPly = game.entries().getLast().ply();
            if (game.entries().size() >= MAX_DECISIONS_PER_GAME || ply - lastPly < MIN_PLY_GAP) {
                return false;
            }
        }
        return player.games.values().stream().flatMap(other -> other.entries().stream())
                .noneMatch(entry -> entry.position().equals(position));
    }

    ChessFairPlay.Assessment record(ChessFairPlay.MoveSample sample, String position, int ply,
                                    ChessFairPlay.Decision decision) {
        Player player = players.computeIfAbsent(sample.playerId(), ignored -> new Player());
        if (players.size() > MAX_PLAYERS) {
            players.pollFirstEntry();
        }
        Game game = player.games.computeIfAbsent(sample.gameId(), ignored -> new Game(new ArrayList<>()));
        if (player.games.size() > MAX_GAMES_PER_PLAYER) {
            player.games.pollFirstEntry();
        }
        game.entries().add(new Entry(position, ply, decision));
        var gameEvidence = evidence(List.of(game));
        var overallEvidence = evidence(player.games.values());
        // A review is not an automatic conviction. Require a larger, distributed sample
        // and stronger agreement for the user-requested automatic hammer policy.
        long highGames = player.games.values().stream()
                .filter(other -> other.entries().size() >= MIN_HIGH_GAME_DECISIONS).count();
        if (highGames >= MIN_REVIEW_GAMES && overallEvidence.qualifyingDecisions() >= MIN_HIGH_DECISIONS
                && overallEvidence.engineMatches() * 100 >= overallEvidence.qualifyingDecisions() * 95) {
            player.reported = true;
            // Repeat a still-high verdict: a previous asynchronous verdict may have arrived
            // after its party closed, when it must not punish anyone on a different board.
            return new ChessFairPlay.Assessment(ChessFairPlay.Status.HIGH_SUSPICION,
                    "High repeated deep-engine agreement across multiple chess games", gameEvidence, overallEvidence);
        }
        if (!player.reported && overallEvidence.qualifyingGames() >= MIN_REVIEW_GAMES
                && overallEvidence.qualifyingDecisions() >= MIN_REVIEW_DECISIONS
                && overallEvidence.engineMatches() * 10 >= overallEvidence.qualifyingDecisions() * 9) {
            player.reported = true;
            return new ChessFairPlay.Assessment(ChessFairPlay.Status.REVIEW,
                    "Repeated deep-engine agreement across multiple chess games", gameEvidence, overallEvidence);
        }
        return new ChessFairPlay.Assessment(ChessFairPlay.Status.ANALYZED, "Position qualified for review",
                gameEvidence, overallEvidence);
    }

    void forget(UUID gameId) {
        for (Player player : players.values()) {
            if (player.games.remove(gameId) != null) {
                player.reported = false;
            }
        }
        players.values().removeIf(player -> player.games.isEmpty());
    }

    private static ChessFairPlay.Evidence evidence(Collection<Game> games) {
        int qualifyingGames = 0;
        int matches = 0;
        var decisions = new ArrayList<ChessFairPlay.Decision>();
        for (Game game : games) {
            if (game.entries().size() >= MIN_GAME_DECISIONS) {
                qualifyingGames++;
            }
            for (Entry entry : game.entries()) {
                var decision = entry.decision();
                decisions.add(decision);
                if (decision.aligned()) {
                    matches++;
                }
            }
        }
        return new ChessFairPlay.Evidence(decisions.size(), matches, qualifyingGames, decisions);
    }
}
