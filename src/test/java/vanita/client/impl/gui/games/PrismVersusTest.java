package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrismVersusTest {
    @Test
    void theSameSeedDealsTheSamePieces() {
        PrismLogic a = new PrismLogic(42);
        PrismLogic b = new PrismLogic(42);
        for (int i = 0; i < 5; i++) {
            assertEquals(a.piece(), b.piece());
            assertEquals(a.next(), b.next());
            a.drop();
            b.drop();
        }
    }

    @Test
    void rowsAndChainsSendGarbage() {
        assertEquals(0, PrismLogic.garbageFor(0, 0));
        assertEquals(0, PrismLogic.garbageFor(1, 0));
        assertEquals(1, PrismLogic.garbageFor(1, 1));
        assertEquals(2, PrismLogic.garbageFor(1, 2));
        assertEquals(1, PrismLogic.garbageFor(2, 0));
        assertEquals(PrismLogic.MAX_GARBAGE, PrismLogic.garbageFor(3, 4));
    }

    @Test
    void aFullRowSendsOneRowOfGarbage() {
        PrismLogic prism = new PrismLogic(1);
        // two colours taking turns: a full row, and no group of four
        for (int x = 0; x < PrismLogic.W; x++) prism.set(x, PrismLogic.H - 1, 1 + x % 2);
        prism.resolve();
        assertEquals(0, prism.at(0, PrismLogic.H - 1));
        assertEquals(1, prism.takeGarbage());
        assertEquals(0, prism.takeGarbage());
    }

    @Test
    void garbageMakesNoColourGroup() {
        PrismLogic prism = new PrismLogic(1);
        for (int x = 0; x < 4; x++) prism.set(x, PrismLogic.H - 1, PrismLogic.GARBAGE);
        prism.resolve();
        assertEquals(PrismLogic.GARBAGE, prism.at(0, PrismLogic.H - 1));
        assertEquals(0, prism.takeGarbage());
    }

    @Test
    void garbagePushesTheWellUp() {
        PrismLogic prism = new PrismLogic(1);
        prism.set(0, PrismLogic.H - 1, 1);
        prism.addGarbage(2, 3);
        assertEquals(1, prism.at(0, PrismLogic.H - 3));
        assertEquals(PrismLogic.GARBAGE, prism.at(0, PrismLogic.H - 1));
        assertEquals(0, prism.at(3, PrismLogic.H - 1));
        assertEquals(0, prism.at(3, PrismLogic.H - 2));
        assertFalse(prism.over());
        prism.set(0, 0, 2);
        prism.addGarbage(1, 0);
        assertTrue(prism.over());
    }

    @Test
    void queuedGarbageComesInAfterTheNextLanding() {
        PrismLogic prism = new PrismLogic(1);
        prism.queueGarbage(2);
        assertEquals(2, prism.garbageIn());
        prism.drop();
        assertEquals(0, prism.garbageIn());
        int grey = 0;
        for (int y = PrismLogic.H - 2; y < PrismLogic.H; y++) {
            for (int x = 0; x < PrismLogic.W; x++) if (prism.at(x, y) == PrismLogic.GARBAGE) grey++;
        }
        assertEquals(2 * (PrismLogic.W - 1), grey);
        prism.queueGarbage(10);
        prism.queueGarbage(10);
        assertEquals(PrismLogic.H, prism.garbageIn());
    }

    @Test
    void rowMasksMarkFilledCells() {
        PrismLogic prism = new PrismLogic(1);
        prism.set(0, PrismLogic.H - 1, 1);
        prism.set(PrismLogic.W - 1, PrismLogic.H - 1, 2);
        int[] masks = prism.rowMasks();
        assertEquals(PrismLogic.H, masks.length);
        assertEquals(0b1000_0001, masks[PrismLogic.H - 1]);
        assertEquals(0, masks[0]);
    }
}
