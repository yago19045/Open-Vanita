package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplenishRulesTest {

    @Test
    void needsIsUnderThePercentOfTheMaxSize() {
        assertTrue(ReplenishRules.needs(31, 64, 50));
        assertFalse(ReplenishRules.needs(32, 64, 50));
        assertTrue(ReplenishRules.needs(7, 16, 50));
        assertFalse(ReplenishRules.needs(8, 16, 50));
        assertTrue(ReplenishRules.needs(63, 64, 99));
        assertFalse(ReplenishRules.needs(64, 64, 99));
    }

    @Test
    void emptyAndUnstackableSlotsNeverNeedIt() {
        assertFalse(ReplenishRules.needs(0, 64, 50));
        assertFalse(ReplenishRules.needs(1, 1, 99));
    }

    @Test
    void sourceIsTheLargestCountAndTheFirstOnATie() {
        assertEquals(1, ReplenishRules.source(new int[]{5, 20, 20, 3}));
        assertEquals(0, ReplenishRules.source(new int[]{7}));
        assertEquals(2, ReplenishRules.source(new int[]{0, 0, 1}));
    }

    @Test
    void noSourceWithoutAnyItems() {
        assertEquals(-1, ReplenishRules.source(new int[0]));
        assertEquals(-1, ReplenishRules.source(new int[]{0, 0}));
    }
}
