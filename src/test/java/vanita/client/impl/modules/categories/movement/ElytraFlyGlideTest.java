package vanita.client.impl.modules.categories.movement;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ElytraFlyGlideTest {
    @Test
    void reopensOnlyAfterTheServerClosedItAndNeverTwoTicksInARow() {
        assertFalse(ElytraFly.reopens(false, 5, 0));
        assertTrue(ElytraFly.reopens(true, 2, 0));
        assertFalse(ElytraFly.reopens(true, 1, 0));
        assertFalse(ElytraFly.reopens(true, 0, 40));
    }

    @Test
    void theTimeoutReopensWithoutTheServer() {
        assertFalse(ElytraFly.reopens(false, 39, 40));
        assertTrue(ElytraFly.reopens(false, 40, 40));
        assertFalse(ElytraFly.reopens(false, 1, 1));
    }

    @Test
    void onlySharedFlagsWithoutTheGlidingBitCloseIt() {
        assertTrue(ElytraFly.closesGlide(0, (byte) 0));
        assertTrue(ElytraFly.closesGlide(0, (byte) 0x08));
        assertFalse(ElytraFly.closesGlide(0, (byte) 0x80));
        assertFalse(ElytraFly.closesGlide(0, (byte) 0x88));
        assertFalse(ElytraFly.closesGlide(6, (byte) 0));
        assertFalse(ElytraFly.closesGlide(0, 0));
    }
}
