package me.skywars2.game.world.chess;

import java.util.List;
import java.util.Set;

import me.skywars2.game.world.chess.ChessPosition.DrawClaim;
import me.skywars2.game.world.chess.ChessPosition.Move;
import me.skywars2.game.world.chess.ChessPosition.Piece;
import me.skywars2.game.world.chess.ChessPosition.PieceType;
import me.skywars2.game.world.chess.ChessPosition.Result;
import me.skywars2.game.world.chess.ChessPosition.Side;

public final class ChessRulesChecks {
    private static final String INITIAL = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    private static final String KIWIPETE = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1";
    private static final String ENDGAME_PERFT = "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1";
    private static final String CASTLES = "r3k2r/8/8/8/8/8/8/R3K2R";
    private static final String[] KNIGHT_CYCLE = {"g1f3", "g8f6", "f3g1", "f6g8"};

    private ChessRulesChecks() {
    }

    public static void main(String[] args) {
        run();
        System.out.println("Chess rules checks passed");
    }

    public static void run() {
        fenAndUci();
        perft("Initial position", ChessPosition.initial(), 20, 400, 8_902, 197_281);
        perft("Kiwipete", ChessPosition.fromFen(KIWIPETE), 48, 2_039, 97_862);
        perft("Endgame", ChessPosition.fromFen(ENDGAME_PERFT), 14, 191, 2_812, 43_238);
        castling();
        enPassant();
        promotions();
        endings();
        repetition();
        moveCounters();
    }

    private static void fenAndUci() {
        ChessPosition initial = ChessPosition.initial();
        equal(INITIAL, initial.toFen(), "Initial FEN");
        equal(KIWIPETE, ChessPosition.fromFen(KIWIPETE).toFen(), "Kiwipete FEN");
        for (int square = 0; square < 64; square++) {
            equal(square, ChessPosition.parseSquare(ChessPosition.squareName(square)), "Square round-trip");
        }
        equal(0, ChessPosition.parseSquare("a1"), "Board origin");
        equal(63, ChessPosition.parseSquare("h8"), "Board endpoint");
        equal(new Piece(Side.WHITE, PieceType.KING), piece(initial, "e1"), "White king");
        equal(new Piece(Side.BLACK, PieceType.QUEEN), piece(initial, "d8"), "Black queen");
        equal(null, piece(initial, "e4"), "Empty square");
        equal("e7e8q", Move.parseUci("e7e8q").uci(), "Promotion UCI round-trip");
        ChessPosition e4 = initial.applyUci("e2e4");
        ChessPosition c5 = e4.applyUci("c7c5");
        equal(INITIAL, initial.toFen(), "Original position immutable");
        equal(Side.BLACK, e4.sideToMove(), "White moved");
        equal("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1", e4.toFen(), "White pawn double step");
        equal("rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq c6 0 2", c5.toFen(), "Black pawn double step");
        equal(List.of(Move.parseUci("e2e4"), Move.parseUci("c7c5")), c5.moveHistory(), "Ordered history");
        equal(List.of(), ChessPosition.fromFen(c5.toFen()).moveHistory(), "FEN starts a new history");
        rejects(() -> initial.applyUci("e2e5"), "Pawn cannot triple-step");
        rejects(() -> initial.applyUci("e7e5"), "Wrong side cannot move");
        rejects(() -> initial.applyUci("e2e4q"), "Promotion on a non-promotion rank");
        rejects(() -> ChessPosition.fromFen("8/8/8/8/8/8/8/8 w - - 0 1"), "FEN missing kings");
        rejects(() -> ChessPosition.fromFen("4k3/8/8/8/8/8/8/4K3 w K - 0 1"), "FEN with missing castling rook");
        rejects(() -> ChessPosition.fromFen("4k3/8/8/8/8/8/8/4K3 w - e6 0 1"), "FEN with missing en passant pawn");
    }

    private static void castling() {
        ChessPosition both = ChessPosition.fromFen(CASTLES + " w KQkq - 0 1");
        allow(both, "e1g1");
        allow(both, "e1c1");
        ChessPosition white = both.applyUci("e1g1");
        equal(new Piece(Side.WHITE, PieceType.KING), piece(white, "g1"), "White castle king");
        equal(new Piece(Side.WHITE, PieceType.ROOK), piece(white, "f1"), "White castle rook");
        equal(null, piece(white, "h1"), "White rook origin vacated");
        equal("kq", white.toFen().split(" ")[2], "White king loses both rights");

        ChessPosition black = ChessPosition.fromFen(CASTLES + " b KQkq - 0 1");
        allow(black, "e8g8");
        allow(black, "e8c8");
        ChessPosition queenSide = black.applyUci("e8c8");
        equal(new Piece(Side.BLACK, PieceType.KING), piece(queenSide, "c8"), "Black castle king");
        equal(new Piece(Side.BLACK, PieceType.ROOK), piece(queenSide, "d8"), "Black castle rook");
        equal("KQ", queenSide.toFen().split(" ")[2], "Black king loses both rights");
        equal("Kk", both.applyUci("a1a8").toFen().split(" ")[2], "Capturing a home rook clears both affected rights");

        deny(ChessPosition.fromFen("4r2k/8/8/8/8/8/8/R3K2R w KQ - 0 1"), "e1g1");
        deny(ChessPosition.fromFen("5r1k/8/8/8/8/8/8/R3K2R w KQ - 0 1"), "e1g1");
        deny(ChessPosition.fromFen("6rk/8/8/8/8/8/8/R3K2R w KQ - 0 1"), "e1g1");
        deny(ChessPosition.fromFen("7k/8/8/8/8/8/7n/4K2R w K - 0 1"), "e1g1");
        deny(ChessPosition.fromFen("7k/8/8/8/8/8/8/RN2K3 w Q - 0 1"), "e1c1");
        allow(ChessPosition.fromFen("1r5k/8/8/8/8/8/8/R3K3 w Q - 0 1"), "e1c1");

        ChessPosition returnedRooks = line(ChessPosition.fromFen("4k2r/8/8/8/8/8/8/4K2R w Kk - 0 1"),
                "h1h2", "h8h7", "h2h1", "h7h8");
        deny(returnedRooks, "e1g1");
        equal(1, returnedRooks.repetitionCount(), "Lost castling rights distinguish repeated boards");
        ChessPosition returnedKing = line(both, "e1f1", "e8f8", "f1e1", "f8e8");
        deny(returnedKing, "e1g1");
        deny(returnedKing, "e1c1");
    }

    private static void enPassant() {
        ChessPosition white = ChessPosition.fromFen("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1");
        ChessPosition taken = white.applyUci("e5d6");
        equal(new Piece(Side.WHITE, PieceType.PAWN), piece(taken, "d6"), "White en passant landing");
        equal(null, piece(taken, "d5"), "White en passant removes victim");
        equal(null, piece(taken, "e5"), "White en passant vacates origin");
        equal(null, piece(ChessPosition.fromFen("4k3/8/8/8/3pP3/8/8/4K3 b - e3 0 1").applyUci("d4e3"), "e4"),
                "Black en passant removes victim");
        ChessPosition expired = line(white, "e1f1", "e8f8");
        deny(expired, "e5d6");
        ChessPosition horizontalPin = ChessPosition.fromFen("4k3/8/8/r4pPK/8/8/8/8 w - f6 0 1");
        deny(horizontalPin, "g5f6");
        ChessPosition checked = ChessPosition.fromFen("4k3/8/8/3pP3/4K3/8/8/8 w - d6 0 1");
        require(checked.inCheck(), "Pawn checks the king");
        allow(checked, "e5d6");
    }

    private static void promotions() {
        ChessPosition white = ChessPosition.fromFen("1r2k3/P7/8/8/8/8/7p/4K3 w - - 0 1");
        for (String target : List.of("a8", "b8")) {
            for (PieceType type : List.of(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT)) {
                Move promotion = new Move(ChessPosition.parseSquare("a7"), ChessPosition.parseSquare(target), type);
                equal(new Piece(Side.WHITE, type), piece(white.apply(promotion), target), "Promotion " + promotion.uci());
            }
        }
        deny(white, "a7a8");
        deny(white, "a7b8");
        ChessPosition black = ChessPosition.fromFen("4k3/8/8/8/8/8/7p/4K3 b - - 0 1");
        equal(new Piece(Side.BLACK, PieceType.KNIGHT), piece(black.applyUci("h2h1n"), "h1"), "Black underpromotion");
        rejects(() -> Move.parseUci("a7a8k"), "Cannot promote to king");
        rejects(() -> Move.parseUci("a7a8p"), "Cannot promote to pawn");
    }

    private static void endings() {
        ChessPosition fool = line(ChessPosition.initial(), "f2f3", "e7e5", "g2g4", "d8h4");
        equal(Result.BLACK_WINS, fool.result(), "Fool's mate");
        equal(Side.BLACK, fool.result().winner(), "Checkmate winner");
        require(fool.result().terminal() && fool.inCheck(), "Mate requires check and ends the game");
        equal(List.of(), fool.legalMoves(), "No response to mate");

        ChessPosition stalemate = ChessPosition.fromFen("7k/5K2/6Q1/8/8/8/8/8 b - - 0 50");
        equal(Result.STALEMATE, stalemate.result(), "Stalemate");
        require(!stalemate.inCheck(), "Stalemate king safe");
        equal(null, stalemate.result().winner(), "Stalemate has no winner");

        material("4k3/8/8/8/8/8/8/4K3", Result.INSUFFICIENT_MATERIAL);
        material("4k3/8/8/8/8/8/8/4KN2", Result.INSUFFICIENT_MATERIAL);
        material("4k3/8/8/8/8/8/8/4KB2", Result.INSUFFICIENT_MATERIAL);
        material("2b1k3/8/8/8/8/3b4/8/4KB2", Result.INSUFFICIENT_MATERIAL);
        material("4k3/8/8/8/3b4/8/8/4KB2", Result.ONGOING);
        material("4k3/8/8/8/8/8/8/4KN1N", Result.ONGOING);
        material("4k3/8/8/8/8/8/8/4K2R", Result.ONGOING);

        ChessPosition pinned = ChessPosition.fromFen("4r2k/8/8/8/8/8/4R3/4K3 w - - 0 1");
        deny(pinned, "e2a2");
        allow(pinned, "e2e8");
    }

    private static void material(String board, Result expected) {
        equal(expected, ChessPosition.fromFen(board + " w - - 0 1").result(), "Material " + board);
    }

    private static void repetition() {
        ChessPosition second = line(ChessPosition.initial(), KNIGHT_CYCLE);
        equal(2, second.repetitionCount(), "Second occurrence");
        equal(Set.of(), second.claimableDraws(), "No draw claim after two occurrences");
        ChessPosition oneMoveShort = line(second, "g1f3", "g8f6", "f3g1");
        equal(Set.of(DrawClaim.THREEFOLD_REPETITION), oneMoveShort.claimableDraws(Move.parseUci("f6g8")),
                "Intended move can claim a third occurrence");
        ChessPosition third = oneMoveShort.applyUci("f6g8");
        equal(3, third.repetitionCount(), "Third occurrence");
        equal(Set.of(DrawClaim.THREEFOLD_REPETITION), third.claimableDraws(), "Third occurrence claim");
        equal(Result.ONGOING, third.result(), "Threefold does not end a game automatically");
        ChessPosition fourth = line(third, KNIGHT_CYCLE);
        equal(Result.ONGOING, fourth.result(), "Fourth occurrence remains claimable");
        ChessPosition fifth = line(fourth, KNIGHT_CYCLE);
        equal(5, fifth.repetitionCount(), "Fifth occurrence");
        equal(Result.FIVEFOLD_REPETITION, fifth.result(), "Fivefold automatically ends the game");
        equal(Set.of(), fifth.claimableDraws(), "No claim needed after automatic draw");
        rejects(() -> fifth.applyUci("g1f3"), "No move after fivefold repetition");

        String[] kingCycle = {"e1f1", "e8f8", "f1e1", "f8e8"};
        ChessPosition available = line(ChessPosition.fromFen("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1"), kingCycle);
        equal(1, available.repetitionCount(), "Legal en passant distinguishes positions");
        ChessPosition irrelevant = line(ChessPosition.fromFen("4k3/8/8/3p4/8/8/8/4K3 w - d6 0 1"), kingCycle);
        equal(2, irrelevant.repetitionCount(), "Uncapturable en passant square does not distinguish positions");
        ChessPosition pinned = line(ChessPosition.fromFen("k3r3/8/8/3pP3/8/8/8/4K3 w - d6 0 1"),
                "e1f1", "a8b8", "f1e1", "b8a8");
        equal(2, pinned.repetitionCount(), "Pinned en passant capture does not distinguish positions");
    }

    private static void moveCounters() {
        String rookEnding = "4k3/8/8/8/8/8/8/R3K3 w - - ";
        ChessPosition clock99 = ChessPosition.fromFen(rookEnding + "99 51");
        Move quietKing = Move.parseUci("e1f1");
        equal(Set.of(), clock99.claimableDraws(), "Fifty-move rule before 100 halfmoves");
        equal(Set.of(DrawClaim.FIFTY_MOVE_RULE), clock99.claimableDraws(quietKing), "Intended fifty-move claim");
        ChessPosition clock100 = clock99.apply(quietKing);
        equal(100, clock100.halfmoveClock(), "Quiet move increments clock");
        equal(Set.of(DrawClaim.FIFTY_MOVE_RULE), clock100.claimableDraws(), "Fifty-move claim at 100 halfmoves");
        equal(Result.ONGOING, clock100.result(), "Claim is optional");
        ChessPosition clock149 = ChessPosition.fromFen(rookEnding + "149 76");
        equal(Result.ONGOING, clock149.result(), "Seventy-five-move boundary before 150 halfmoves");
        ChessPosition clock150 = clock149.apply(quietKing);
        equal(150, clock150.halfmoveClock(), "Seventy-five-move boundary clock");
        equal(Result.SEVENTY_FIVE_MOVE_RULE, clock150.result(), "Seventy-five-move automatic draw");
        rejects(() -> clock150.applyUci("e8f8"), "No move after seventy-five-move rule");
        ChessPosition mate = ChessPosition.fromFen("7k/8/5KQ1/8/8/8/8/8 w - - 149 76").applyUci("g6g7");
        equal(150, mate.halfmoveClock(), "Mate also reaches 150 halfmoves");
        equal(Result.WHITE_WINS, mate.result(), "Checkmate takes precedence");
        equal(0, ChessPosition.fromFen("4k3/8/8/8/8/8/P7/4K3 w - - 99 51").applyUci("a2a3").halfmoveClock(),
                "Pawn move resets clock");
        equal(0, ChessPosition.fromFen("4k3/8/8/8/8/8/8/rR2K3 w - - 99 51").applyUci("b1a1").halfmoveClock(),
                "Capture resets clock");
    }

    private static void perft(String positionName, ChessPosition position, long... expected) {
        for (int index = 0; index < expected.length; index++) {
            int depth = index + 1;
            equal(expected[index], countNodes(position, depth), positionName + " perft depth " + depth);
        }
    }

    private static long countNodes(ChessPosition position, int depth) {
        List<Move> moves = position.legalMoves();
        if (depth == 1) {
            return moves.size();
        }
        long nodes = 0;
        for (Move move : moves) {
            nodes += countNodes(position.apply(move), depth - 1);
        }
        return nodes;
    }

    private static ChessPosition line(ChessPosition position, String... moves) {
        ChessPosition current = position;
        for (String move : moves) {
            current = current.applyUci(move);
        }
        return current;
    }

    private static Piece piece(ChessPosition position, String square) {
        return position.piece(ChessPosition.parseSquare(square));
    }

    private static void allow(ChessPosition position, String move) {
        require(position.legalMoves().contains(Move.parseUci(move)), "Expected legal move " + move + " in " + position.toFen());
    }

    private static void deny(ChessPosition position, String move) {
        require(!position.legalMoves().contains(Move.parseUci(move)), "Unexpected legal move " + move + " in " + position.toFen());
        rejects(() -> position.applyUci(move), "Applying illegal move " + move);
    }

    private static void rejects(Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError(message);
    }

    private static void equal(Object expected, Object actual, String message) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }

    private static void require(boolean passed, String message) {
        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
