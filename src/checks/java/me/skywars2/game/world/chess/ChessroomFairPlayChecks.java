package me.skywars2.game.world.chess;

import java.util.UUID;
import me.skywars2.game.world.chess.fairplay.ChessFairPlay;

/** Supplies completed worker verdicts to the native coordinator without an OP command or reflection. */
public final class ChessroomFairPlayChecks {
    private ChessroomFairPlayChecks() {}

    public static void deliver(Chessroom room, UUID game, UUID player, ChessFairPlay.Assessment assessment) {
        room.assessment(game, player, assessment);
    }
}
