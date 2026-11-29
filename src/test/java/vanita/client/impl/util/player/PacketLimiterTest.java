package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacketLimiterTest {

    @Test
    void hitsStopAtNinetyASecondAndComeBackAfterIt() {
        PacketLimiter limiter = new PacketLimiter();
        for (int i = 0; i < PacketLimiter.INTERACTS; i++) assertTrue(limiter.admit(0, true, true, false, false));
        assertFalse(limiter.admit(10, true, true, false, false));
        assertFalse(limiter.admit(10, false, false, true, false), "a swing waits too");
        assertTrue(limiter.admit(10, true, true, false, true), "an important dig still goes");
        assertTrue(limiter.admit(1001, true, true, false, false));
    }

    @Test
    void theGlobalWindowCountsUsesAsWell() {
        PacketLimiter limiter = new PacketLimiter();
        for (int i = 0; i < PacketLimiter.GLOBAL; i++) assertTrue(limiter.admit(0, true, false, false, false));
        assertFalse(limiter.admit(0, true, false, false, false));
        assertTrue(limiter.admit(0, true, false, false, true));
        assertTrue(limiter.admit(0, false, false, false, false), "movement is never counted");
    }
}
