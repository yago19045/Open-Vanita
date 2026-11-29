package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.ChessBoard.Move;
import vanita.client.impl.gui.games.ChessLogic.Result;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChessLogicTest {

    private static Move move(String from, String to) {
        return new Move(ChessBoard.square(from), ChessBoard.square(to));
    }

    private static void play(ChessLogic chess, String... moves) {
        for (String m : moves) assertTrue(chess.play(move(m.substring(0, 2), m.substring(2, 4))), m);
    }

    @Test
    void quickestMateEndsTheGame() {
        ChessLogic chess = new ChessLogic();
        play(chess, "f2f3", "e7e5", "g2g4", "d8h4");
        assertEquals(Result.BLACK_WINS, chess.result());
        assertFalse(chess.play(move("a2", "a3")));
    }

    @Test
    void illegalMovesAreRefused() {
        ChessLogic chess = new ChessLogic();
        assertFalse(chess.play(move("e2", "e5")));
        assertFalse(chess.play(move("e7", "e5")));
        assertEquals(0, chess.moveCount());
    }

    @Test
    void stalemate() {
        ChessLogic chess = new ChessLogic();
        chess.reset(ChessBoard.fen("7k/8/5Q2/8/8/8/8/6K1 w - - 0 1"));
        play(chess, "f6f7");
        assertEquals(Result.STALEMATE, chess.result());
    }

    @Test
    void threefoldRepetition() {
        ChessLogic chess = new ChessLogic();
        play(chess, "g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1");
        assertFalse(chess.over());
        play(chess, "f6g8");
        assertEquals(Result.REPETITION, chess.result());
    }

    @Test
    void fiftyMoveRule() {
        ChessLogic chess = new ChessLogic();
        chess.reset(ChessBoard.fen("4k3/8/8/8/8/8/R7/4K3 w - - 99 80"));
        play(chess, "a2a3");
        assertEquals(Result.FIFTY_MOVES, chess.result());
    }

    @Test
    void capturingTheLastPieceIsADraw() {
        ChessLogic chess = new ChessLogic();
        chess.reset(ChessBoard.fen("4k3/8/8/8/8/8/3r4/4K3 w - - 0 1"));
        play(chess, "e1d2");
        assertEquals(Result.MATERIAL, chess.result());
    }

    @Test
    void promotionOffersEveryPiece() {
        ChessLogic chess = new ChessLogic();
        chess.reset(ChessBoard.fen("8/P6k/8/8/8/8/8/K7 w - - 0 1"));
        assertEquals(4, chess.movesFrom(ChessBoard.square("a7")).size());
        assertTrue(chess.play(new Move(ChessBoard.square("a7"), ChessBoard.square("a8"), ChessBoard.KNIGHT)));
        assertEquals(ChessBoard.KNIGHT, chess.board().piece(ChessBoard.square("a8")));
    }

    @Test
    void computerFindsMateInOne() {
        ChessBoard b = ChessBoard.fen("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1");
        assertEquals(move("a1", "a8"), ChessAI.best(b, 2, new Random(1)));
    }

    @Test
    void computerTakesAHangingQueen() {
        ChessBoard b = ChessBoard.fen("4k3/8/8/3q4/8/8/8/3RK3 w - - 0 1");
        assertEquals(move("d1", "d5"), ChessAI.best(b, 1, new Random(1)));
    }

    @Test
    void computerAnswersFromTheStartQuickly() {
        long started = System.nanoTime();
        Move m = ChessAI.best(ChessBoard.start(), 3, new Random(1));
        assertNotNull(m);
        assertTrue(ChessBoard.start().legalMoves().contains(m));
        assertTrue(System.nanoTime() - started < 10_000_000_000L);
    }
}
