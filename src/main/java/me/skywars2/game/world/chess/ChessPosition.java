package me.skywars2.game.world.chess;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Immutable standard chess position, including the game history since the starting FEN. */
public final class ChessPosition {
    public enum Side {
        WHITE(1, 0), BLACK(-1, 7);

        private final int pawnDirection;
        private final int backRank;

        Side(int pawnDirection, int backRank) {
            this.pawnDirection = pawnDirection;
            this.backRank = backRank;
        }

        public Side opposite() {
            return this == WHITE ? BLACK : WHITE;
        }
    }

    public enum PieceType {
        KING('k'), QUEEN('q'), ROOK('r'), BISHOP('b'), KNIGHT('n'), PAWN('p');

        private final char symbol;

        PieceType(char symbol) {
            this.symbol = symbol;
        }

        private boolean canPromoteTo() {
            return this != KING && this != PAWN;
        }

        private static PieceType fromSymbol(char symbol) {
            return switch (symbol) {
                case 'k' -> KING;
                case 'q' -> QUEEN;
                case 'r' -> ROOK;
                case 'b' -> BISHOP;
                case 'n' -> KNIGHT;
                case 'p' -> PAWN;
                default -> throw new IllegalArgumentException("Invalid chess piece: " + symbol);
            };
        }
    }

    public record Piece(Side side, PieceType type) {
        public Piece {
            Objects.requireNonNull(side);
            Objects.requireNonNull(type);
        }

        private char fenSymbol() {
            return side == Side.WHITE ? Character.toUpperCase(type.symbol) : type.symbol;
        }
    }

    public record Move(int from, int to, PieceType promotion) {
        public Move {
            requireSquare(from);
            requireSquare(to);
            if (from == to || (promotion != null && !promotion.canPromoteTo())) {
                throw new IllegalArgumentException("Invalid chess move");
            }
        }

        public Move(int from, int to) {
            this(from, to, null);
        }

        public static Move parseUci(String uci) {
            int length = uci.length();
            if (length != 4 && length != 5) {
                throw new IllegalArgumentException("Invalid UCI move: " + uci);
            }
            PieceType promotion = length == 5 ? PieceType.fromSymbol(uci.charAt(4)) : null;
            return new Move(parseSquare(uci.substring(0, 2)), parseSquare(uci.substring(2, 4)), promotion);
        }

        public String uci() {
            String squares = squareName(from) + squareName(to);
            return promotion == null ? squares : squares + promotion.symbol;
        }
    }

    public enum Result {
        ONGOING(null),
        WHITE_WINS(Side.WHITE),
        BLACK_WINS(Side.BLACK),
        STALEMATE(null),
        INSUFFICIENT_MATERIAL(null),
        FIVEFOLD_REPETITION(null),
        SEVENTY_FIVE_MOVE_RULE(null);

        private final Side winner;

        Result(Side winner) {
            this.winner = winner;
        }

        public Side winner() {
            return winner;
        }

        public boolean terminal() {
            return this != ONGOING;
        }
    }

    public enum DrawClaim {
        THREEFOLD_REPETITION, FIFTY_MOVE_RULE
    }

    private static final String INITIAL_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    private static final String CASTLING_FIELDS = "KQkq";
    private static final int NO_SQUARE = -1;
    private static final int[][] STRAIGHT = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] DIAGONAL = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    private static final int[][] KNIGHT = {{1, 2}, {2, 1}, {-1, 2}, {-2, 1}, {1, -2}, {2, -1}, {-1, -2}, {-2, -1}};
    private static final PieceType[] PROMOTIONS = {PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT};

    private final Piece[] board;
    private final Side sideToMove;
    private final int castlingRights;
    private final int enPassant;
    private final int halfmoveClock;
    private final int fullmoveNumber;
    private final ChessPosition previous;
    private final Move lastMove;
    private final int repetitionEnPassant;
    private volatile List<Move> cachedLegalMoves;
    private volatile Result cachedResult;

    private ChessPosition(Piece[] board, Side sideToMove, int castlingRights, int enPassant,
                          int halfmoveClock, int fullmoveNumber, ChessPosition previous, Move lastMove) {
        this.board = board;
        this.sideToMove = sideToMove;
        this.castlingRights = castlingRights;
        this.enPassant = enPassant;
        this.halfmoveClock = halfmoveClock;
        this.fullmoveNumber = fullmoveNumber;
        this.previous = previous;
        this.lastMove = lastMove;
        // FEN preserves a double-step target even when it confers no legal capture.
        this.repetitionEnPassant = legalEnPassantSquare();
    }

    public static ChessPosition initial() {
        return fromFen(INITIAL_FEN);
    }

    public static ChessPosition fromFen(String fen) {
        String[] fields = fen.strip().split("\\s+");
        if (fields.length != 6) {
            throw new IllegalArgumentException("A FEN must have six fields");
        }
        Piece[] board = parseBoard(fields[0]);
        Side side = switch (fields[1]) {
            case "w" -> Side.WHITE;
            case "b" -> Side.BLACK;
            default -> throw new IllegalArgumentException("Invalid FEN side to move");
        };
        int castlingRights = parseCastlingRights(fields[2], board);
        int enPassant = fields[3].equals("-") ? NO_SQUARE : parseSquare(fields[3]);
        if (enPassant != NO_SQUARE) {
            int expectedRank = side == Side.WHITE ? 5 : 2;
            if (rank(enPassant) != expectedRank || board[enPassant] != null
                    || !matches(board[enPassant - 8 * side.pawnDirection], side.opposite(), PieceType.PAWN)
                    || board[enPassant + 8 * side.pawnDirection] != null) {
                throw new IllegalArgumentException("Invalid FEN en passant square");
            }
        }
        int halfmoveClock = Integer.parseInt(fields[4]);
        int fullmoveNumber = Integer.parseInt(fields[5]);
        if (halfmoveClock < 0 || fullmoveNumber < 1) {
            throw new IllegalArgumentException("Invalid FEN move counters");
        }
        return new ChessPosition(board, side, castlingRights, enPassant, halfmoveClock, fullmoveNumber, null, null);
    }

    private static Piece[] parseBoard(String field) {
        String[] ranks = field.split("/", -1);
        if (ranks.length != 8) {
            throw new IllegalArgumentException("A FEN board must have eight ranks");
        }
        Piece[] board = new Piece[64];
        int whiteKings = 0;
        int blackKings = 0;
        for (int rank = 0; rank < 8; rank++) {
            int file = 0;
            for (char symbol : ranks[7 - rank].toCharArray()) {
                if (symbol >= '1' && symbol <= '8') {
                    file += symbol - '0';
                } else {
                    if (file >= 8) {
                        throw new IllegalArgumentException("Invalid FEN rank width");
                    }
                    Side side = Character.isUpperCase(symbol) ? Side.WHITE : Side.BLACK;
                    PieceType type = PieceType.fromSymbol(Character.toLowerCase(symbol));
                    if (type == PieceType.KING) {
                        if (side == Side.WHITE) {
                            whiteKings++;
                        } else {
                            blackKings++;
                        }
                    }
                    if (type == PieceType.PAWN && (rank == 0 || rank == 7)) {
                        throw new IllegalArgumentException("Pawn on a FEN back rank");
                    }
                    board[square(file, rank)] = new Piece(side, type);
                    file++;
                }
            }
            if (file != 8) {
                throw new IllegalArgumentException("Invalid FEN rank width");
            }
        }
        if (whiteKings != 1 || blackKings != 1) {
            throw new IllegalArgumentException("A FEN board must have one king per side");
        }
        return board;
    }

    private static int parseCastlingRights(String field, Piece[] board) {
        if (field.equals("-")) {
            return 0;
        }
        int rights = 0;
        for (char symbol : field.toCharArray()) {
            int index = CASTLING_FIELDS.indexOf(symbol);
            if (index < 0 || (rights & (1 << index)) != 0) {
                throw new IllegalArgumentException("Invalid FEN castling rights");
            }
            Side side = index < 2 ? Side.WHITE : Side.BLACK;
            int rookFile = index % 2 == 0 ? 7 : 0;
            if (!matches(board[square(4, side.backRank)], side, PieceType.KING)
                    || !matches(board[square(rookFile, side.backRank)], side, PieceType.ROOK)) {
                throw new IllegalArgumentException("Invalid FEN castling pieces");
            }
            rights |= 1 << index;
        }
        return rights;
    }

    public String toFen() {
        StringBuilder fen = new StringBuilder(90);
        for (int rank = 7; rank >= 0; rank--) {
            int empty = 0;
            for (int file = 0; file < 8; file++) {
                Piece piece = board[square(file, rank)];
                if (piece == null) {
                    empty++;
                    continue;
                }
                if (empty > 0) {
                    fen.append(empty);
                    empty = 0;
                }
                fen.append(piece.fenSymbol());
            }
            if (empty > 0) {
                fen.append(empty);
            }
            if (rank != 0) {
                fen.append('/');
            }
        }
        fen.append(sideToMove == Side.WHITE ? " w " : " b ");
        if (castlingRights == 0) {
            fen.append('-');
        } else {
            for (int index = 0; index < CASTLING_FIELDS.length(); index++) {
                if ((castlingRights & (1 << index)) != 0) {
                    fen.append(CASTLING_FIELDS.charAt(index));
                }
            }
        }
        return fen.append(' ').append(enPassant == NO_SQUARE ? "-" : squareName(enPassant))
                .append(' ').append(halfmoveClock).append(' ').append(fullmoveNumber).toString();
    }

    public static int parseSquare(String name) {
        if (name.length() != 2 || !inside(name.charAt(0) - 'a', name.charAt(1) - '1')) {
            throw new IllegalArgumentException("Invalid chess square: " + name);
        }
        return square(name.charAt(0) - 'a', name.charAt(1) - '1');
    }

    public static String squareName(int square) {
        requireSquare(square);
        return new String(new char[] {(char) ('a' + file(square)), (char) ('1' + rank(square))});
    }

    public Piece piece(int square) {
        requireSquare(square);
        return board[square];
    }

    public Side sideToMove() {
        return sideToMove;
    }

    public int halfmoveClock() {
        return halfmoveClock;
    }

    public int fullmoveNumber() {
        return fullmoveNumber;
    }

    public List<Move> moveHistory() {
        List<Move> moves = new ArrayList<>();
        for (ChessPosition position = this; position.lastMove != null; position = position.previous) {
            moves.add(position.lastMove);
        }
        Collections.reverse(moves);
        return List.copyOf(moves);
    }

    public boolean inCheck() {
        return attacked(board, kingSquare(board, sideToMove), sideToMove.opposite());
    }

    /** Moves that obey the movement and king-safety rules, even after an automatic draw. */
    public List<Move> legalMoves() {
        List<Move> cached = cachedLegalMoves;
        if (cached != null) {
            return cached;
        }
        List<Move> candidates = new ArrayList<>();
        for (int from = 0; from < board.length; from++) {
            Piece moving = board[from];
            if (moving != null && moving.side == sideToMove) {
                addCandidates(candidates, from, moving.type);
            }
        }
        int king = kingSquare(board, sideToMove);
        Piece[] scratch = new Piece[64];
        candidates.removeIf(move -> !leavesKingSafe(move, king, scratch));
        List<Move> legal = List.copyOf(candidates);
        cachedLegalMoves = legal;
        return legal;
    }

    public ChessPosition applyUci(String uci) {
        return apply(Move.parseUci(uci));
    }

    public ChessPosition apply(Move move) {
        if (result().terminal() || !legalMoves().contains(move)) {
            throw new IllegalArgumentException("Illegal chess move: " + move);
        }
        Piece moving = board[move.from];
        Piece captured = board[move.to];
        boolean pawn = moving.type == PieceType.PAWN;
        int rights = castlingRights;
        if (moving.type == PieceType.KING) {
            rights &= ~(castlingBit(sideToMove, true) | castlingBit(sideToMove, false));
        }
        if (moving.type == PieceType.ROOK) {
            rights = removeRookRight(rights, move.from, sideToMove);
        }
        if (captured != null && captured.type == PieceType.ROOK) {
            rights = removeRookRight(rights, move.to, captured.side);
        }
        int nextEnPassant = pawn && Math.abs(move.to - move.from) == 16 ? (move.from + move.to) / 2 : NO_SQUARE;
        int nextHalfmoveClock = pawn || captured != null ? 0 : halfmoveClock + 1;
        int nextFullmoveNumber = sideToMove == Side.BLACK ? Math.incrementExact(fullmoveNumber) : fullmoveNumber;
        Piece[] nextBoard = board.clone();
        playOn(nextBoard, move);
        return new ChessPosition(nextBoard, sideToMove.opposite(), rights, nextEnPassant,
                nextHalfmoveClock, nextFullmoveNumber, this, move);
    }

    public Result result() {
        Result cached = cachedResult;
        if (cached != null) {
            return cached;
        }
        Result result = computeResult();
        cachedResult = result;
        return result;
    }

    private Result computeResult() {
        if (legalMoves().isEmpty()) {
            if (!inCheck()) {
                return Result.STALEMATE;
            }
            return sideToMove == Side.WHITE ? Result.BLACK_WINS : Result.WHITE_WINS;
        }
        if (insufficientMaterial()) {
            return Result.INSUFFICIENT_MATERIAL;
        }
        if (halfmoveClock >= 150) {
            return Result.SEVENTY_FIVE_MOVE_RULE;
        }
        if (repetitionCount() >= 5) {
            return Result.FIVEFOLD_REPETITION;
        }
        return Result.ONGOING;
    }

    public Set<DrawClaim> claimableDraws() {
        return result().terminal() ? Set.of() : drawClaims();
    }

    /** Draw claims available before making the indicated legal move. */
    public Set<DrawClaim> claimableDraws(Move intendedMove) {
        return apply(intendedMove).drawClaims();
    }

    private Set<DrawClaim> drawClaims() {
        EnumSet<DrawClaim> claims = EnumSet.noneOf(DrawClaim.class);
        if (halfmoveClock >= 100) {
            claims.add(DrawClaim.FIFTY_MOVE_RULE);
        }
        if (repetitionCount() >= 3) {
            claims.add(DrawClaim.THREEFOLD_REPETITION);
        }
        return Set.copyOf(claims);
    }

    public int repetitionCount() {
        int count = 1;
        int steps = 1;
        for (ChessPosition position = previous; position != null && steps <= halfmoveClock; position = position.previous) {
            if (position.castlingRights != castlingRights) {
                break;
            }
            if (position.sideToMove == sideToMove && position.repetitionEnPassant == repetitionEnPassant
                    && Arrays.equals(board, position.board)) {
                count++;
            }
            steps++;
        }
        return count;
    }

    private int legalEnPassantSquare() {
        if (enPassant == NO_SQUARE) {
            return NO_SQUARE;
        }
        int king = kingSquare(board, sideToMove);
        int originRank = rank(enPassant) - sideToMove.pawnDirection;
        for (int deltaFile : new int[] {-1, 1}) {
            int originFile = file(enPassant) + deltaFile;
            if (inside(originFile, originRank)) {
                int from = square(originFile, originRank);
                if (matches(board[from], sideToMove, PieceType.PAWN)
                        && leavesKingSafe(new Move(from, enPassant), king, new Piece[64])) {
                    return enPassant;
                }
            }
        }
        return NO_SQUARE;
    }

    private boolean insufficientMaterial() {
        int bishops = 0;
        int knights = 0;
        int bishopColor = -1;
        for (int square = 0; square < board.length; square++) {
            Piece piece = board[square];
            if (piece == null) {
                continue;
            }
            switch (piece.type) {
                case KING -> { }
                case KNIGHT -> knights++;
                case BISHOP -> {
                    int color = (file(square) + rank(square)) % 2;
                    if (bishopColor != -1 && bishopColor != color) {
                        return false;
                    }
                    bishopColor = color;
                    bishops++;
                }
                default -> {
                    return false;
                }
            }
        }
        return bishops + knights <= 1 || knights == 0;
    }

    private void addCandidates(List<Move> moves, int from, PieceType type) {
        switch (type) {
            case PAWN -> addPawnMoves(moves, from);
            case KNIGHT -> addDirectionalMoves(moves, from, KNIGHT, 1);
            case BISHOP -> addDirectionalMoves(moves, from, DIAGONAL, 7);
            case ROOK -> addDirectionalMoves(moves, from, STRAIGHT, 7);
            case QUEEN -> {
                addDirectionalMoves(moves, from, STRAIGHT, 7);
                addDirectionalMoves(moves, from, DIAGONAL, 7);
            }
            case KING -> {
                addDirectionalMoves(moves, from, STRAIGHT, 1);
                addDirectionalMoves(moves, from, DIAGONAL, 1);
                addCastles(moves, from);
            }
        }
    }

    private void addPawnMoves(List<Move> moves, int from) {
        int file = file(from);
        int oneRank = rank(from) + sideToMove.pawnDirection;
        int one = square(file, oneRank);
        if (board[one] == null) {
            addPawnMove(moves, from, one);
            if (rank(from) == sideToMove.backRank + sideToMove.pawnDirection) {
                int two = one + 8 * sideToMove.pawnDirection;
                if (board[two] == null) {
                    moves.add(new Move(from, two));
                }
            }
        }
        for (int deltaFile : new int[] {-1, 1}) {
            int targetFile = file + deltaFile;
            if (!inside(targetFile, oneRank)) {
                continue;
            }
            int target = square(targetFile, oneRank);
            if (target == enPassant || capturable(board[target])) {
                addPawnMove(moves, from, target);
            }
        }
    }

    private static void addPawnMove(List<Move> moves, int from, int to) {
        if (rank(to) == 0 || rank(to) == 7) {
            for (PieceType promotion : PROMOTIONS) {
                moves.add(new Move(from, to, promotion));
            }
        } else {
            moves.add(new Move(from, to));
        }
    }

    private void addDirectionalMoves(List<Move> moves, int from, int[][] directions, int limit) {
        for (int[] direction : directions) {
            int file = file(from) + direction[0];
            int rank = rank(from) + direction[1];
            for (int distance = 1; distance <= limit && inside(file, rank); distance++) {
                int target = square(file, rank);
                Piece piece = board[target];
                if (piece == null || capturable(piece)) {
                    moves.add(new Move(from, target));
                }
                if (piece != null) {
                    break;
                }
                file += direction[0];
                rank += direction[1];
            }
        }
    }

    private boolean capturable(Piece piece) {
        return piece != null && piece.side != sideToMove && piece.type != PieceType.KING;
    }

    private void addCastles(List<Move> moves, int from) {
        int rights = castlingBit(sideToMove, true) | castlingBit(sideToMove, false);
        if ((castlingRights & rights) == 0 || from != square(4, sideToMove.backRank)
                || attacked(board, from, sideToMove.opposite())) {
            return;
        }
        Piece[] scratch = new Piece[64];
        if ((castlingRights & castlingBit(sideToMove, true)) != 0
                && board[from + 1] == null && board[from + 2] == null
                && leavesKingSafe(new Move(from, from + 1), from, scratch)) {
            moves.add(new Move(from, from + 2));
        }
        if ((castlingRights & castlingBit(sideToMove, false)) != 0
                && board[from - 1] == null && board[from - 2] == null && board[from - 3] == null
                && leavesKingSafe(new Move(from, from - 1), from, scratch)) {
            moves.add(new Move(from, from - 2));
        }
    }

    private boolean leavesKingSafe(Move move, int king, Piece[] scratch) {
        System.arraycopy(board, 0, scratch, 0, board.length);
        playOn(scratch, move);
        return !attacked(scratch, move.from == king ? move.to : king, sideToMove.opposite());
    }

    private static void playOn(Piece[] board, Move move) {
        Piece moving = board[move.from];
        if (moving.type == PieceType.PAWN && file(move.from) != file(move.to) && board[move.to] == null) {
            board[move.to - 8 * moving.side.pawnDirection] = null;
        }
        if (moving.type == PieceType.KING && Math.abs(move.to - move.from) == 2) {
            boolean kingSide = move.to > move.from;
            int rookFrom = move.from + (kingSide ? 3 : -4);
            int rookTo = move.from + (kingSide ? 1 : -1);
            board[rookTo] = board[rookFrom];
            board[rookFrom] = null;
        }
        board[move.from] = null;
        board[move.to] = move.promotion == null ? moving : new Piece(moving.side, move.promotion);
    }

    private static boolean attacked(Piece[] board, int target, Side by) {
        int file = file(target);
        int rank = rank(target);
        int pawnRank = rank - by.pawnDirection;
        if (matchesAt(board, file - 1, pawnRank, by, PieceType.PAWN)
                || matchesAt(board, file + 1, pawnRank, by, PieceType.PAWN)) {
            return true;
        }
        for (int[] offset : KNIGHT) {
            if (matchesAt(board, file + offset[0], rank + offset[1], by, PieceType.KNIGHT)) {
                return true;
            }
        }
        return attackedAlong(board, file, rank, by, STRAIGHT, PieceType.ROOK)
                || attackedAlong(board, file, rank, by, DIAGONAL, PieceType.BISHOP);
    }

    private static boolean attackedAlong(Piece[] board, int targetFile, int targetRank, Side by,
                                          int[][] directions, PieceType slider) {
        for (int[] direction : directions) {
            int file = targetFile + direction[0];
            int rank = targetRank + direction[1];
            boolean adjacent = true;
            while (inside(file, rank)) {
                Piece piece = board[square(file, rank)];
                if (piece != null) {
                    if (piece.side == by && (piece.type == slider || piece.type == PieceType.QUEEN
                            || (adjacent && piece.type == PieceType.KING))) {
                        return true;
                    }
                    break;
                }
                file += direction[0];
                rank += direction[1];
                adjacent = false;
            }
        }
        return false;
    }

    private static boolean matchesAt(Piece[] board, int file, int rank, Side side, PieceType type) {
        return inside(file, rank) && matches(board[square(file, rank)], side, type);
    }

    private static boolean matches(Piece piece, Side side, PieceType type) {
        return piece != null && piece.side == side && piece.type == type;
    }

    private static int kingSquare(Piece[] board, Side side) {
        for (int square = 0; square < board.length; square++) {
            if (matches(board[square], side, PieceType.KING)) {
                return square;
            }
        }
        throw new IllegalStateException("Missing " + side + " king");
    }

    private static int castlingBit(Side side, boolean kingSide) {
        int offset = side == Side.WHITE ? 0 : 2;
        return 1 << (offset + (kingSide ? 0 : 1));
    }

    private static int removeRookRight(int rights, int rookSquare, Side side) {
        if (rookSquare == square(7, side.backRank)) {
            return rights & ~castlingBit(side, true);
        }
        if (rookSquare == square(0, side.backRank)) {
            return rights & ~castlingBit(side, false);
        }
        return rights;
    }

    private static boolean inside(int file, int rank) {
        return file >= 0 && file < 8 && rank >= 0 && rank < 8;
    }

    private static int square(int file, int rank) {
        return rank * 8 + file;
    }

    private static int file(int square) {
        return square % 8;
    }

    private static int rank(int square) {
        return square / 8;
    }

    private static void requireSquare(int square) {
        if (square < 0 || square >= 64) {
            throw new IllegalArgumentException("Invalid chess square: " + square);
        }
    }
}
