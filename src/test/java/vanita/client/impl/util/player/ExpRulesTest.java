package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpRulesTest {

    @Test
    void withoutGrimAThrowNeverWaitsForTheAim() {
        assertTrue(ExpRules.aimReady(false, false, 10f));
        assertEquals(90f, ExpRules.throwPitch(false, 10f));
    }

    @Test
    void withGrimAThrowNeedsTheAimAlreadySent() {
        assertFalse(ExpRules.aimReady(true, false, 90f));
        assertFalse(ExpRules.aimReady(true, true, 79f));
        assertTrue(ExpRules.aimReady(true, true, 80f));
        assertEquals(85f, ExpRules.throwPitch(true, 85f));
    }

    @Test
    void everyPieceAtOrOverTheThresholdIsRepaired() {
        assertTrue(ExpRules.repaired(new float[]{0.8f, 0.95f, 1f}, 0.8f));
    }

    @Test
    void onePieceUnderIsNot() {
        assertFalse(ExpRules.repaired(new float[]{0.9f, 0.79f, 1f}, 0.8f));
    }

    @Test
    void noMendingPiecesCountsAsRepaired() {
        assertTrue(ExpRules.repaired(new float[0], 0.8f));
    }

    @Test
    void aFullThresholdNeedsEveryPieceFull() {
        assertTrue(ExpRules.repaired(new float[]{1f, 1f}, 1f));
        assertFalse(ExpRules.repaired(new float[]{1f, 0.999f}, 1f));
    }
}
