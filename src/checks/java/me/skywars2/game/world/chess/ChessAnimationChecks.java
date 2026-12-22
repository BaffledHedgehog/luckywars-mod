package me.skywars2.game.world.chess;

public final class ChessAnimationChecks {
    private ChessAnimationChecks() {}

    public static void main(String[] args) {
        for (var type : ChessPosition.PieceType.values()) {
            double height = ChessMoveAnimation.height(type);
            require(ChessMoveAnimation.lift(type, 0) == 0 && ChessMoveAnimation.lift(type, 12) == 0,
                    "jump endpoints rest on the board");
            require(ChessMoveAnimation.lift(type, 6) == 1.5 * height, "model-relative apex");
            double lastStep = Double.POSITIVE_INFINITY;
            for (int tick = 1; tick <= 6; tick++) {
                double rise = ChessMoveAnimation.lift(type, tick) - ChessMoveAnimation.lift(type, tick - 1);
                require(rise > 0 && rise < lastStep, "upward motion eases out toward the apex");
                require(Math.abs(ChessMoveAnimation.lift(type, tick) - ChessMoveAnimation.lift(type, 12 - tick)) < 1e-12,
                        "symmetric parabolic descent eases in");
                lastStep = rise;
            }
        }
        require(ChessMoveAnimation.progress(-1) == 0 && ChessMoveAnimation.progress(99) == 1,
                "animation cannot overshoot either square");
        require(ChessMoveAnimation.LANDING_TICKS == ChessMoveAnimation.TRAVEL_TICKS + 1,
                "landing sound waits for final native display interpolation");
        System.out.println("Chess animation checks passed");
    }

    private static void require(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
