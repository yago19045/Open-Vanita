package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.PrismLogic.Block;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrismHoldTest {

    private static List<Integer> colors(List<Block> blocks) {
        return blocks.stream().map(Block::color).toList();
    }

    @Test
    void holdingBringsOutTheNextPieceThenSwapsBack() {
        PrismLogic prism = new PrismLogic(new Random(1));
        List<Integer> first = colors(prism.piece());
        List<Integer> next = colors(prism.next());
        assertTrue(prism.held().isEmpty());
        assertTrue(prism.hold());
        assertEquals(next, colors(prism.piece()));
        assertEquals(first, colors(prism.held()));
        prism.drop();
        assertTrue(prism.hold());
        assertEquals(first, colors(prism.piece()));
    }

    @Test
    void onlyOneHoldPerPiece() {
        PrismLogic prism = new PrismLogic(new Random(1));
        assertTrue(prism.hold());
        assertFalse(prism.canHold());
        assertFalse(prism.hold());
        prism.drop();
        assertTrue(prism.canHold());
    }

    /** Full rows in a checkerboard of two colours, so only the rows clear and no colour group does. */
    private static void fillRows(PrismLogic prism, int rows) {
        for (int y = PrismLogic.H - rows; y < PrismLogic.H; y++) {
            for (int x = 0; x < PrismLogic.W; x++) prism.set(x, y, (x + y) % 2 + 1);
        }
    }

    @Test
    void clearingEnoughBlocksRaisesTheLevel() {
        PrismLogic prism = new PrismLogic(new Random(1));
        float slow = prism.interval();
        fillRows(prism, 3);
        prism.resolve();
        assertEquals(PrismLogic.LEVEL_BLOCKS, prism.cleared());
        assertEquals(2, prism.level());
        assertTrue(prism.interval() < slow);
        assertEquals(3 * PrismLogic.W * 10, prism.score());
        // Clears on a higher level are worth more.
        fillRows(prism, 1);
        prism.resolve();
        assertEquals(3 * PrismLogic.W * 10 + PrismLogic.W * 10 * 2, prism.score());
    }

    @Test
    void theClearedBlocksAreKeptForTheScreen() {
        PrismLogic prism = new PrismLogic(new Random(1));
        fillRows(prism, 1);
        prism.resolve();
        assertEquals(1, prism.clears().size());
        assertEquals(PrismLogic.W, prism.clears().get(0).size());
        assertTrue(prism.clears().get(0).contains(new Block(0, PrismLogic.H - 1, (PrismLogic.H - 1) % 2 + 1)));
    }

    @Test
    void landingIsCounted() {
        PrismLogic prism = new PrismLogic(new Random(1));
        prism.drop();
        prism.drop();
        assertEquals(2, prism.pieces());
    }
}
