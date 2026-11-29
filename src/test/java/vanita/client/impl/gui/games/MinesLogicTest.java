package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.MinesLogic.Difficulty;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinesLogicTest {

    @Test
    void firstRevealIsNeverAMineAndOpensAPatch() {
        for (int seed = 0; seed < 50; seed++) {
            MinesLogic mines = new MinesLogic(Difficulty.HARD, new Random(seed));
            mines.reveal(5, 5);
            assertFalse(mines.over(), "seed " + seed);
            assertEquals(0, mines.around(5, 5), "seed " + seed);
            int count = 0;
            for (int y = 0; y < mines.height(); y++) {
                for (int x = 0; x < mines.width(); x++) if (mines.isMine(x, y)) count++;
            }
            assertEquals(Difficulty.HARD.mines, count);
        }
    }

    @Test
    void emptyCellsFloodOpenUpToTheNumbers() {
        MinesLogic mines = new MinesLogic(Difficulty.EASY, new Random(1));
        mines.setMines(mines.index(8, 8));
        mines.reveal(0, 0);
        assertTrue(mines.isOpen(7, 7));
        assertEquals(1, mines.around(7, 7));
        assertFalse(mines.isOpen(8, 8));
        // Everything but the mine is open: that is a win.
        assertTrue(mines.won());
        assertTrue(mines.isFlag(8, 8));
    }

    @Test
    void revealingAMineLoses() {
        MinesLogic mines = new MinesLogic(Difficulty.EASY, new Random(1));
        mines.setMines(mines.index(4, 4), mines.index(0, 8));
        mines.reveal(4, 4);
        assertTrue(mines.over());
        assertFalse(mines.won());
        assertTrue(mines.exploded(4, 4));
        assertTrue(mines.isOpen(0, 8), "every mine shows");
    }

    @Test
    void flaggedCellsCannotBeRevealed() {
        MinesLogic mines = new MinesLogic(Difficulty.EASY, new Random(1));
        mines.setMines(mines.index(4, 4), mines.index(0, 8));
        mines.toggleFlag(4, 4);
        assertEquals(1, mines.minesLeft());
        mines.reveal(4, 4);
        assertFalse(mines.over());
        mines.toggleFlag(4, 4);
        assertEquals(2, mines.minesLeft());
    }

    @Test
    void numberWithItsFlagsPlacedOpensTheRest() {
        MinesLogic mines = new MinesLogic(Difficulty.EASY, new Random(1));
        mines.setMines(mines.index(4, 4), mines.index(0, 8));
        mines.reveal(3, 3);
        assertTrue(mines.isOpen(3, 3));
        assertFalse(mines.isOpen(2, 2));
        mines.toggleFlag(4, 4);
        mines.reveal(3, 3);
        assertTrue(mines.isOpen(2, 2));
        // The flood reaches every safe cell here.
        assertTrue(mines.won());
    }

    @Test
    void wrongFlagMakesTheChordLose() {
        MinesLogic mines = new MinesLogic(Difficulty.EASY, new Random(1));
        mines.setMines(mines.index(4, 4), mines.index(0, 8));
        mines.reveal(3, 3);
        mines.toggleFlag(2, 2);
        mines.reveal(3, 3);
        assertTrue(mines.over());
        assertTrue(mines.exploded(4, 4));
    }

    @Test
    void clockRunsOnlyWhilePlaying() {
        MinesLogic mines = new MinesLogic(Difficulty.EASY, new Random(1));
        mines.tick(1);
        assertEquals(0, mines.elapsed());
        mines.setMines(mines.index(4, 4), mines.index(0, 8));
        mines.tick(1);
        mines.reveal(4, 4);
        mines.tick(1);
        assertEquals(1, mines.elapsed());
    }
}
