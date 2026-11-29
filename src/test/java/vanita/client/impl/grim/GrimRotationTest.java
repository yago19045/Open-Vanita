package vanita.client.impl.grim;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrimRotationTest {

    private final Object a = "a";
    private final Object b = "b";

    @BeforeEach
    void setUp() {
        GrimRotation.reset();
    }

    @AfterEach
    void tearDown() {
        GrimRotation.reset();
    }

    @Test
    void withoutARequestThePacketKeepsTheRealRotation() {
        GrimRotation.lock();
        assertFalse(GrimRotation.isLocked());
        assertNull(GrimRotation.current());
        assertEquals(10f, GrimRotation.yaw(10f));
        assertEquals(-5f, GrimRotation.pitch(-5f));
    }

    @Test
    void theHighestPriorityWinsAndALaterTieReplaces() {
        GrimRotation.request(a, GrimRotation.DEFAULT, 1f, 1f);
        GrimRotation.request(b, GrimRotation.SURROUND, 2f, 2f);
        GrimRotation.request(a, GrimRotation.AUTO_CRYSTAL, 3f, 3f);
        assertSame(b, GrimRotation.current().owner());
        GrimRotation.request(a, GrimRotation.SELF_TRAP, 4f, 4f);
        assertSame(a, GrimRotation.current().owner());

        GrimRotation.lock();
        assertTrue(GrimRotation.isLocked());
        assertEquals(4f, GrimRotation.lockedYaw());
        assertEquals(4f, GrimRotation.lockedPitch());
        assertEquals(4f, GrimRotation.yaw(90f));
        assertEquals(4f, GrimRotation.pitch(0f));
    }

    @Test
    void aRequestLastsOneTick() {
        GrimRotation.request(a, GrimRotation.DEFAULT, 1f, 2f);
        GrimRotation.lock();
        GrimRotation.endTick();
        assertFalse(GrimRotation.isLocked());
        GrimRotation.lock();
        assertFalse(GrimRotation.isLocked());
        assertEquals(7f, GrimRotation.yaw(7f));
    }

    @Test
    void aRequestAfterTheLockWaitsForTheNextTick() {
        GrimRotation.request(a, GrimRotation.DEFAULT, 1f, 1f);
        GrimRotation.lock();
        GrimRotation.request(b, GrimRotation.SPEEDMINE, 5f, 5f);
        assertEquals(1f, GrimRotation.yaw(0f));
        assertSame(a, GrimRotation.current().owner());

        GrimRotation.endTick();
        assertSame(b, GrimRotation.current().owner());
        GrimRotation.lock();
        assertEquals(5f, GrimRotation.yaw(0f));
    }

    @Test
    void outrankedMeansAnotherOwnersAimGoesOut() {
        assertFalse(GrimRotation.outranked(a));
        GrimRotation.request(a, GrimRotation.DEFAULT, 1f, 1f);
        assertFalse(GrimRotation.outranked(a));
        assertTrue(GrimRotation.outranked(b));
        GrimRotation.lock();
        assertTrue(GrimRotation.outranked(b));
    }

    @Test
    void instantBeatsEveryPriorityButMaxValue() {
        GrimRotation.request(a, GrimRotation.SPEEDMINE, 1f, 1f);
        GrimRotation.request(null, GrimRotation.INSTANT, 2f, 2f);
        assertNull(GrimRotation.current().owner());
        GrimRotation.request(b, GrimRotation.SPEEDMINE, 3f, 3f);
        assertNull(GrimRotation.current().owner());
        GrimRotation.request(b, Integer.MAX_VALUE, 4f, 4f);
        assertSame(b, GrimRotation.current().owner());
    }

    @Test
    void resetDropsTheRequestAndTheLock() {
        GrimRotation.request(a, GrimRotation.DEFAULT, 1f, 1f);
        GrimRotation.lock();
        GrimRotation.request(b, GrimRotation.DEFAULT, 2f, 2f);
        GrimRotation.reset();
        assertFalse(GrimRotation.isLocked());
        assertNull(GrimRotation.current());
    }

    @Test
    void afterTheLockCurrentIsWhatThePacketCarries() {
        GrimRotation.lock();
        GrimRotation.request(a, GrimRotation.DEFAULT, 1f, 1f);
        assertNull(GrimRotation.current());
        GrimRotation.endTick();
        assertSame(a, GrimRotation.current().owner());
    }

    @Test
    void aRequestAfterTheLockIsOutrankedUntilItLocks() {
        GrimRotation.lock();
        GrimRotation.request(a, GrimRotation.DEFAULT, 1f, 1f);
        assertTrue(GrimRotation.outranked(a));
        assertFalse(GrimRotation.outranked(b));
        GrimRotation.endTick();
        assertFalse(GrimRotation.outranked(a));
        GrimRotation.lock();
        assertFalse(GrimRotation.outranked(a));
        assertTrue(GrimRotation.outranked(b));
    }

    @Test
    void aLateRequestUnderAnotherOwnersLockIsOutranked() {
        GrimRotation.request(b, GrimRotation.SURROUND, 2f, 2f);
        GrimRotation.lock();
        GrimRotation.request(a, GrimRotation.SPEEDMINE, 1f, 1f);
        assertTrue(GrimRotation.outranked(a));
        assertFalse(GrimRotation.outranked(b));
        assertEquals(2f, GrimRotation.yaw(0f));
    }
}
