package vanita.client.impl.modules.categories.player;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoMineCandidatesTest {
    private static final BlockPos A = new BlockPos(1, 64, 0);
    private static final BlockPos B = new BlockPos(0, 64, 1);

    @Test
    void aLowerPriorityNeverReplacesAHigherPick() {
        AutoMineCandidates picks = new AutoMineCandidates();
        assertTrue(picks.offer(700, A, null, false));
        assertFalse(picks.offer(600, B, null, false));
        assertEquals(A, picks.primary);
        assertEquals(700, picks.priority);
    }

    @Test
    void aHigherOrEqualPriorityReplacesThePick() {
        AutoMineCandidates picks = new AutoMineCandidates();
        picks.offer(600, A, B, false);
        assertTrue(picks.offer(600, B, null, false));
        assertEquals(B, picks.primary);
        assertNull(picks.secondary);
    }

    @Test
    void anEmptyPickOrACancelLetsAnyOfferIn() {
        AutoMineCandidates picks = new AutoMineCandidates();
        picks.offer(700, null, null, false);
        assertTrue(picks.offer(5, A, null, false));
        picks.offer(1500, B, null, true);
        assertTrue(picks.offer(100, A, null, false));
        assertEquals(A, picks.primary);
    }

    @Test
    void secondaryKeepsThePrimaryOrBecomesIt() {
        AutoMineCandidates picks = new AutoMineCandidates();
        picks.secondary(A);
        assertEquals(A, picks.primary);
        picks.secondary(B);
        assertEquals(A, picks.primary);
        assertEquals(B, picks.secondary);
    }

    @Test
    void movementSyncWaitsLongerBetweenDoublesStarts() {
        assertEquals(1, AutoMineCandidates.doubleDelay(false));
        assertEquals(2, AutoMineCandidates.doubleDelay(true));
    }
}
