package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.ChessBoard.Move;
import vanita.client.impl.gui.games.ChessLogic.Result;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChessExtrasTest {

    private static Move move(String m) {
        int promo = m.length() > 4 ? "nbrq".indexOf(m.charAt(4)) + ChessBoard.KNIGHT : 0;
        return new Move(ChessBoard.square(m.substring(0, 2)), ChessBoard.square(m.substring(2, 4)), promo);
    }

    private static void play(ChessLogic chess, String... moves) {
        for (String m : moves) assertTrue(chess.play(move(m)), m);
    }

    @Test
    void movesAreWrittenInAlgebraicNotation() {
        ChessLogic chess = new ChessLogic();
        play(chess, "e2e4", "d7d5", "e4d5", "g8f6", "f1b5", "c7c6", "g1f3", "c6b5", "e1g1");
        assertEquals(List.of("e4", "d5", "exd5", "Nf6", "Bb5+", "c6", "Nf3", "cxb5", "O-O"), chess.notation());
    }

    @Test
    void mateIsMarked() {
        ChessLogic chess = new ChessLogic();
        play(chess, "f2f3", "e7e5", "g2g4", "d8h4");
        assertEquals("Qh4#", chess.notation().get(3));
    }

    @Test
    void twoPiecesReachingOneSquareNameTheirFile() {
        ChessLogic chess = new ChessLogic();
        chess.reset(ChessBoard.fen("4k3/8/8/8/8/8/4K3/R6R w - - 0 1"));
        play(chess, "a1d1");
        assertEquals("Rad1", chess.notation().get(0));
    }

    @Test
    void longCastlingAndPromotion() {
        ChessLogic chess = new ChessLogic();
        chess.reset(ChessBoard.fen("8/P3k3/8/8/8/8/8/R3K3 w Q - 0 1"));
        play(chess, "e1c1", "e7e6", "a7a8q");
        assertEquals(List.of("O-O-O", "Ke6", "a8=Q"), chess.notation());
    }

    @Test
    void undoTakesBackTheLastMove() {
        ChessLogic chess = new ChessLogic();
        String start = chess.board().key();
        play(chess, "e2e4", "e7e5");
        String afterE4 = chess.board().key();
        assertTrue(chess.undo());
        assertEquals(1, chess.moveCount());
        assertEquals(List.of("e4"), chess.notation());
        assertTrue(chess.undo());
        assertEquals(start, chess.board().key());
        assertEquals(0, chess.moveCount());
        assertFalse(chess.undo());
        play(chess, "e2e4", "e7e5");
        assertEquals(afterE4, chess.board().key());
    }

    @Test
    void undoLeavesAFinishedGame() {
        ChessLogic chess = new ChessLogic();
        play(chess, "f2f3", "e7e5", "g2g4", "d8h4");
        assertTrue(chess.over());
        chess.undo();
        assertEquals(Result.PLAYING, chess.result());
        assertTrue(chess.play(move("a7a6")));
    }

    @Test
    void undoForgetsRepeatedPositions() {
        ChessLogic chess = new ChessLogic();
        play(chess, "g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1", "f6g8");
        assertEquals(Result.REPETITION, chess.result());
        chess.undo();
        chess.undo();
        play(chess, "f3g1");
        assertFalse(chess.over());
    }

    @Test
    void capturedPiecesAreKept() {
        ChessLogic chess = new ChessLogic();
        play(chess, "e2e4", "d7d5", "e4d5", "d8d5");
        assertEquals(List.of(0, 0, -ChessBoard.PAWN, ChessBoard.PAWN), chess.taken());
        chess.undo();
        assertEquals(3, chess.taken().size());
    }

    @Test
    void enPassantTakesThePawnBeside() {
        ChessLogic chess = new ChessLogic();
        play(chess, "e2e4", "a7a6", "e4e5", "d7d5", "e5d6");
        assertEquals(-ChessBoard.PAWN, chess.taken().get(4));
        assertEquals("exd6", chess.notation().get(4));
    }
}
