package me.skywars2.game.world.chess;

/** Model heights include the exported 1.25 display scale. A parabola eases out, then in vertically. */
final class ChessMoveAnimation {
    static final int TRAVEL_TICKS = 12;
    static final int LANDING_TICKS = TRAVEL_TICKS + 1; // Finish the final one-tick native display interpolation.

    private ChessMoveAnimation() {}

    static float height(ChessPosition.PieceType type) {
        return switch (type) {
            case PAWN -> 1.435546875F;
            case ROOK -> 1.611328125F;
            case KNIGHT, BISHOP -> 1.904296875F;
            case QUEEN -> 2.197265625F;
            case KING -> 2.5F;
        };
    }

    static double progress(int ticks) {
        return Math.clamp((double) ticks / TRAVEL_TICKS, 0, 1);
    }

    static double lift(ChessPosition.PieceType type, int ticks) {
        double progress = progress(ticks);
        return 4 * (1.5 * height(type)) * progress * (1 - progress);
    }
}
