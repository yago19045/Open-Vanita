package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.PrismLogic.Block;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrismLogicTest {

    private static int minX(PrismLogic prism) {
        return prism.piece().stream().mapToInt(Block::x).min().orElseThrow();
    }

    @Test
    void pieceStopsAtTheWalls() {
        PrismLogic prism = new PrismLogic(new Random(1));
        for (int i = 0; i < 20; i++) prism.move(-1);
        assertEquals(0, minX(prism));
        assertFalse(prism.move(-1));
    }

    @Test
    void droppedPieceLandsOnTheFloor() {
        PrismLogic prism = new PrismLogic(new Random(1));
        prism.drop();
        int blocks = 0;
        for (int y = 0; y < PrismLogic.H; y++) {
            for (int x = 0; x < PrismLogic.W; x++) if (prism.at(x, y) != 0) blocks++;
        }
        // Three blocks, unless they happened to clear (they cannot: fewer than four).
        assertEquals(3, blocks);
        boolean onFloor = false;
        for (int x = 0; x < PrismLogic.W; x++) onFloor |= prism.at(x, PrismLogic.H - 1) != 0;
        assertTrue(onFloor);
    }

    @Test
    void fullRowClears() {
        PrismLogic prism = new PrismLogic(new Random(1));
        int y = PrismLogic.H - 1;
        // Alternating colours, so no colour group forms.
        for (int x = 0; x < PrismLogic.W; x++) prism.set(x, y, 1 + x % 2);
        prism.resolve();
        for (int x = 0; x < PrismLogic.W; x++) assertEquals(0, prism.at(x, y));
        assertEquals(PrismLogic.W * 10, prism.score());
    }

    @Test
    void fourOfAColourClear() {
        PrismLogic prism = new PrismLogic(new Random(1));
        int y = PrismLogic.H - 1;
        prism.set(0, y, 3);
        prism.set(1, y, 3);
        prism.set(1, y - 1, 3);
        prism.set(2, y - 1, 3);
        prism.set(2, y, 1);
        prism.resolve();
        assertEquals(0, prism.at(0, y));
        assertEquals(0, prism.at(1, y - 1));
        assertEquals(1, prism.at(2, y));
    }

    @Test
    void fallingBlocksChain() {
        PrismLogic prism = new PrismLogic(new Random(1));
        int y = PrismLogic.H - 1;
        // A colour-2 group clears; the 1 resting on it drops beside three more 1s and clears too.
        for (int x = 0; x < 4; x++) prism.set(x, y, 2);
        prism.set(4, y, 1);
        prism.set(5, y, 1);
        prism.set(6, y, 1);
        prism.set(3, y - 1, 1);
        prism.resolve();
        assertEquals(2, prism.lastChain());
        for (int x = 0; x < 7; x++) assertEquals(0, prism.at(x, y));
    }

    @Test
    void cyclingColoursRotatesThem() {
        PrismLogic prism = new PrismLogic(new Random(1));
        int first = prism.piece().get(0).color();
        prism.cycleColors();
        assertEquals(first, prism.piece().get(1).color());
    }

    @Test
    void stackingToTheTopEndsTheGame() {
        PrismLogic prism = new PrismLogic(new Random(1));
        for (int y = 0; y < PrismLogic.H; y++) {
            // Two columns either side of the spawn, colours that never make a group of four.
            prism.set(3, y, 1 + y % 2);
            prism.set(4, y, 3 + y % 2);
        }
        for (int i = 0; i < 5 && !prism.over(); i++) prism.drop();
        assertTrue(prism.over());
    }
}
