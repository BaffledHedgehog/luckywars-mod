package me.skywars2.game.world.chess.fairplay;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

public final class ChessFairPlayChecks {
    private static final String FEN = "r1b2rk1/ppp2ppp/2np1n2/2b1p3/2B1P3/P1NP1N2/1PP2PPP/R1BQ1RK1 w - - 0 16";
    private static final String BOOK_POSITION = "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -";

    private ChessFairPlayChecks() {}

    public static void main(String[] args) throws Exception {
        run();
        if (args.length == 1) {
            runWithStockfish(args[0]);
        }
    }

    public static void run() throws Exception {
        require(OpeningPositions.load("").contains(BOOK_POSITION), "bundled opening prefix missing");
        var game = UUID.randomUUID();
        var player = UUID.randomUUID();
        var matching = sample(game, player, "c1e3");
        var deviating = sample(game, player, "a3a4");
        var exact = transcript(false, false);
        var decision = FairPlayHistory.decision(matching, exact);
        require(decision != null && decision.aligned() && decision.centipawnLoss() == 0
                && decision.shallowDepth() == 5 && decision.deepDepth() == 10, "qualified engine match missing");
        var miss = FairPlayHistory.decision(deviating, exact);
        require(miss != null && !miss.aligned() && miss.centipawnLoss() == 49, "qualified engine miss missing");
        require(FairPlayHistory.decision(matching, transcript(true, false)) == null,
                "same shallow and deep move qualified");
        require(FairPlayHistory.decision(matching, transcript(false, true)) == null,
                "bounded MultiPV line qualified");

        var history = new FairPlayHistory();
        var result = history.record(matching, "position0", 40, decision);
        require(result.gameEvidence().qualifyingDecisions() == 1, "missing game evidence");
        require(!history.eligible(matching, "position0", 52), "repeated position counted");
        require(!history.eligible(matching, "adjacent", 44), "adjacent position counted");
        for (int index = 1; index < 24; index++) {
            result = history.record(matching, "position" + index, 40 + index * 6, decision);
        }
        require(result.status() == ChessFairPlay.Status.ANALYZED, "single-game play triggered review");
        require(!history.eligible(matching, "after-cap", 200), "uncapped single game");
        history.forget(game);

        var reviewHistory = new FairPlayHistory();
        for (int gameIndex = 0; gameIndex < 3; gameIndex++) {
            var next = sample(UUID.randomUUID(), player, "c1e3");
            var nextDecision = FairPlayHistory.decision(next, exact);
            for (int index = 0; index < 6; index++) {
                result = reviewHistory.record(next, "position" + gameIndex + "-" + index, 36 + index * 6, nextDecision);
            }
            if (gameIndex < 2) {
                require(result.status() != ChessFairPlay.Status.REVIEW, "insufficient games triggered review");
            }
        }
        require(result.status() == ChessFairPlay.Status.REVIEW && result.evidence().qualifyingGames() == 3
                        && result.evidence().engineMatches() == 18 && result.gameEvidence().qualifyingDecisions() == 6,
                "multi-game review evidence missing");
        require(highSuspicionEvidence().status() == ChessFairPlay.Status.HIGH_SUSPICION,
                "larger distributed engine agreement did not trigger high suspicion");
        require(distributedEvidence(7, 0).status() != ChessFairPlay.Status.HIGH_SUSPICION,
                "23 decisions triggered automatic punishment");
        require(distributedEvidence(8, 2).status() != ChessFairPlay.Status.HIGH_SUSPICION,
                "ordinary review-level agreement triggered automatic punishment");
        require(distributedEvidence(8, 1).status() == ChessFairPlay.Status.HIGH_SUSPICION,
                "one deviation in 24 decisions incorrectly prevented high suspicion");
    }

    /** Native downstream checks use the real classifier with deterministic UCI transcripts. */
    public static ChessFairPlay.Assessment highSuspicionEvidence() {
        return distributedEvidence(8, 0);
    }

    private static ChessFairPlay.Assessment distributedEvidence(int finalGameDecisions, int misses) {
        var history = new FairPlayHistory();
        var player = UUID.randomUUID();
        ChessFairPlay.Assessment result = null;
        for (int gameIndex = 0; gameIndex < 3; gameIndex++) {
            var game = UUID.randomUUID();
            int count = gameIndex == 2 ? finalGameDecisions : 8;
            for (int index = 0; index < count; index++) {
                var next = sample(game, player, gameIndex == 0 && index < misses ? "a3a4" : "c1e3");
                var decision = FairPlayHistory.decision(next, transcript(false, false));
                result = history.record(next, "position-" + gameIndex + "-" + index, 36 + index * 6, decision);
            }
        }
        return result;
    }

    public static void runWithStockfish(String executable) throws Exception {
        try (var engine = UciStockfish.start(executable, () -> false)) {
            var result = engine.search(FEN, () -> false);
            require(result != null && result.engine().startsWith("Stockfish "),
                    "real Stockfish search lacked exact MultiPV iterations");
        }
        String old = System.getProperty("skywars2.chess.stockfish");
        System.setProperty("skywars2.chess.stockfish", executable);
        try (var analysis = ChessFairPlay.configured()) {
            var result = analysis.submit(sample(UUID.randomUUID(), UUID.randomUUID(), "c1e3"))
                    .get(5, TimeUnit.SECONDS);
            require(result.status() == ChessFairPlay.Status.SKIPPED || result.status() == ChessFairPlay.Status.ANALYZED,
                    "configured worker returned " + result.status() + " (" + result.detail() + ")");
            require(!result.detail().equals("Recorded opening position"), "engine fixture unexpectedly in the book");
        } finally {
            if (old == null) {
                System.clearProperty("skywars2.chess.stockfish");
            } else {
                System.setProperty("skywars2.chess.stockfish", old);
            }
        }
    }

    private static ChessFairPlay.MoveSample sample(UUID game, UUID player, String move) {
        return new ChessFairPlay.MoveSample(game, player, FEN, move, 39, false, 1_000_000_000);
    }

    private static UciStockfish.Search transcript(boolean obvious, boolean bound) {
        var transcript = new UciStockfish.Transcript();
        line(transcript, 5, 1, 23, obvious ? "c1e3" : "d1e2", false);
        line(transcript, 5, 2, 4, obvious ? "d1e2" : "c1e3", false);
        line(transcript, 5, 3, -8, "a3a4", false);
        for (int depth : new int[]{9, 10}) {
            line(transcript, depth, 1, 34, "c1e3", bound);
            line(transcript, depth, 2, -4, "d1e2", false);
            line(transcript, depth, 3, -15, "a3a4", false);
        }
        return transcript.result("Stockfish 19", "bestmove c1e3 ponder c5e3");
    }

    private static void line(UciStockfish.Transcript transcript, int depth, int rank, int score,
                             String move, boolean bound) {
        transcript.accept("info depth " + depth + " seldepth 15 multipv " + rank + " score cp " + score
                + (bound ? " lowerbound" : "") + " nodes 1234 nps 12345 time 100 pv " + move);
    }

    private static void require(boolean passed, String message) {
        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
