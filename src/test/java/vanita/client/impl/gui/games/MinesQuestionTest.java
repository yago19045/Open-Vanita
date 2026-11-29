package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.MinesLogic.Difficulty;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinesQuestionTest {

    private static MinesLogic board(int... cells) {
        MinesLogic mines = new MinesLogic(Difficulty.EASY, new Random(1));
        int[] at = new int[cells.length / 2];
        for (int k = 0; k < at.length; k++) at[k] = mines.index(cells[k * 2], cells[k * 2 + 1]);
        mines.setMines(at);
        return mines;
    }

    @Test
    void rightClickCyclesFlagQuestionAndNothing() {
        MinesLogic mines = board(8, 8);
        mines.toggleFlag(0, 0);
        assertTrue(mines.isFlag(0, 0));
        assertEquals(0, mines.minesLeft());
        mines.toggleFlag(0, 0);
        assertFalse(mines.isFlag(0, 0));
        assertTrue(mines.isQuestion(0, 0));
        assertEquals(1, mines.minesLeft());
        mines.toggleFlag(0, 0);
        assertFalse(mines.isFlag(0, 0));
        assertFalse(mines.isQuestion(0, 0));
    }

    @Test
    void aQuestionMarkDoesNotStopTheReveal() {
        MinesLogic mines = board(4, 4);
        mines.toggleFlag(0, 0);
        mines.toggleFlag(0, 0);
        mines.reveal(0, 0);
        assertTrue(mines.isOpen(0, 0));
        assertFalse(mines.isQuestion(0, 0));
    }

    @Test
    void chordCountsFlagsButNotQuestionMarks() {
        MinesLogic mines = board(4, 4);
        mines.reveal(3, 3);
        assertEquals(1, mines.around(3, 3));
        mines.toggleFlag(4, 4);
        mines.toggleFlag(4, 4);
        mines.reveal(3, 3);
        assertFalse(mines.isOpen(2, 2));
        mines.toggleFlag(4, 4);
        mines.toggleFlag(4, 4);
        mines.reveal(3, 3);
        assertTrue(mines.isOpen(2, 2));
        // The flag was the only mine, so the chord clears the board.
        assertTrue(mines.won());
    }

    @Test
    void aClearingIsCountedRingByRing() {
        MinesLogic mines = board(8, 8);
        mines.reveal(0, 0);
        assertEquals(0, mines.depth(0, 0));
        assertEquals(1, mines.depth(1, 1));
        assertEquals(3, mines.depth(3, 0));
        assertEquals(5, mines.depth(5, 5));
    }

    @Test
    void minesAreCountedOutFromTheOneThatWentOff() {
        MinesLogic mines = board(0, 0, 3, 0, 8, 8);
        mines.reveal(0, 0);
        assertTrue(mines.over());
        assertTrue(mines.exploded(0, 0));
        assertEquals(3, mines.depth(3, 0));
        assertEquals(8, mines.depth(8, 8));
    }
}
