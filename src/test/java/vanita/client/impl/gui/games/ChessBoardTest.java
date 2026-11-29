package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.ChessBoard.Move;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChessBoardTest {

    /** Counts the leaf positions {@code depth} plies down; the well-known totals catch any wrong move rule. */
    private static long perft(ChessBoard board, int depth) {
        if (depth == 0) return 1;
        long total = 0;
        for (Move m : board.legalMoves()) total += perft(board.play(m), depth - 1);
        return total;
    }

    @Test
    void startPosition() {
        ChessBoard start = ChessBoard.start();
        assertEquals(20, perft(start, 1));
        assertEquals(400, perft(start, 2));
        assertEquals(8902, perft(start, 3));
    }

    @Test
    void castlingAndEnPassantHeavyPosition() {
        ChessBoard b = ChessBoard.fen("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1");
        assertEquals(48, perft(b, 1));
        assertEquals(2039, perft(b, 2));
        assertEquals(97862, perft(b, 3));
    }

    @Test
    void endgameWithDiscoveredChecks() {
        ChessBoard b = ChessBoard.fen("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1");
        assertEquals(14, perft(b, 1));
        assertEquals(191, perft(b, 2));
        assertEquals(2812, perft(b, 3));
    }

    @Test
    void promotionsAndPins() {
        ChessBoard b = ChessBoard.fen("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1");
        assertEquals(6, perft(b, 1));
        assertEquals(264, perft(b, 2));
        assertEquals(9467, perft(b, 3));
    }

    @Test
    void middlegameWithAPawnAboutToPromote() {
        ChessBoard b = ChessBoard.fen("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8");
        assertEquals(44, perft(b, 1));
        assertEquals(1486, perft(b, 2));
        assertEquals(62379, perft(b, 3));
    }

    @Test
    void castlingMovesTheRookAndEndsTheRights() {
        ChessBoard b = ChessBoard.fen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
        ChessBoard after = b.play(new Move(ChessBoard.square("e1"), ChessBoard.square("g1")));
        assertEquals(ChessBoard.ROOK, after.piece(ChessBoard.square("f1")));
        assertEquals(0, after.piece(ChessBoard.square("h1")));
        ChessBoard back = after.play(new Move(ChessBoard.square("e8"), ChessBoard.square("e7")));
        assertFalse(back.legalMoves().stream().anyMatch(m -> m.from() == ChessBoard.square("g1") && Math.abs(m.to() - m.from()) == 2));
    }

    @Test
    void enPassantTakesThePawnBeside() {
        ChessBoard b = ChessBoard.fen("4k3/3p4/8/4P3/8/8/8/4K3 b - - 0 1")
                .play(new Move(ChessBoard.square("d7"), ChessBoard.square("d5")));
        Move take = new Move(ChessBoard.square("e5"), ChessBoard.square("d6"));
        assertTrue(b.legalMoves().contains(take));
        ChessBoard after = b.play(take);
        assertEquals(0, after.piece(ChessBoard.square("d5")));
        assertEquals(ChessBoard.PAWN, after.piece(ChessBoard.square("d6")));
    }

    @Test
    void insufficientMaterial() {
        assertTrue(ChessBoard.fen("4k3/8/8/8/8/8/8/4K3 w - - 0 1").insufficientMaterial());
        assertTrue(ChessBoard.fen("4k3/8/8/8/8/8/8/4KN2 w - - 0 1").insufficientMaterial());
        assertTrue(ChessBoard.fen("2b1k3/8/8/8/8/8/8/4KB2 w - - 0 1").insufficientMaterial());
        assertFalse(ChessBoard.fen("4k3/8/8/8/8/8/8/2B1KB2 w - - 0 1").insufficientMaterial());
        assertFalse(ChessBoard.fen("4k3/8/8/8/8/8/4P3/4K3 w - - 0 1").insufficientMaterial());
    }
}
