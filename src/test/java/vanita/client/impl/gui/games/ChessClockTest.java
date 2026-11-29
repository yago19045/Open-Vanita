package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChessClockTest {
    @Test
    void onlyTheRunningSideLosesTime() {
        ChessClock clock = new ChessClock(300_000, 0);
        assertEquals(290_000, clock.left(ChessBoard.WHITE, 10_000));
        assertEquals(300_000, clock.left(ChessBoard.BLACK, 10_000));
        clock.switchTo(ChessBoard.BLACK, 10_000);
        assertEquals(290_000, clock.left(ChessBoard.WHITE, 50_000));
        assertEquals(260_000, clock.left(ChessBoard.BLACK, 50_000));
    }

    @Test
    void setOverridesAndStopFreezes() {
        ChessClock clock = new ChessClock(300_000, 0);
        clock.switchTo(ChessBoard.BLACK, 0);
        clock.set(ChessBoard.WHITE, 123_000, 5_000);
        assertEquals(123_000, clock.left(ChessBoard.WHITE, 99_000));
        clock.stop(10_000);
        assertEquals(290_000, clock.left(ChessBoard.BLACK, 99_000));
        assertEquals(0, new ChessClock(1_000, 0).left(ChessBoard.WHITE, 5_000));
    }
}
