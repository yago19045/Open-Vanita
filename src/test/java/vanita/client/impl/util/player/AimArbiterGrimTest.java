package vanita.client.impl.util.player;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vanita.client.impl.grim.GrimRotation;
import vanita.client.impl.modules.categories.client.AntiCheat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AimArbiterGrimTest {

    private final Object aura = "aura";
    private final Object mine = "mine";

    @BeforeEach
    void setUp() {
        AntiCheat module = new AntiCheat();
        module.mode.set(AntiCheat.Mode.GrimV3);
        GrimRotation.reset();
        AimArbiter.clear();
    }

    @AfterEach
    void tearDown() {
        GrimRotation.reset();
        AimArbiter.clear();
        AntiCheat.INSTANCE = null;
    }

    @Test
    void requestsGoToGrimRotationWithTheirPriority() {
        AimArbiter.request(aura, AimArbiter.KILL_AURA, 10f, 20f);
        AimArbiter.request(mine, AimArbiter.SPEEDMINE, 30f, 40f);
        assertSame(mine, GrimRotation.current().owner());
        assertEquals(AimArbiter.SPEEDMINE, GrimRotation.current().priority());
        assertArrayEquals(new float[]{30f, 40f}, AimArbiter.current());
        assertTrue(AimArbiter.outranked(aura));
        assertFalse(AimArbiter.outranked(mine));
    }

    @Test
    void thePacketCarriesOnlyTheLock() {
        AimArbiter.request(aura, AimArbiter.KILL_AURA, 10f, 20f);
        assertEquals(90f, AimArbiter.yaw(90f));
        GrimRotation.lock();
        assertEquals(10f, AimArbiter.yaw(90f));
        assertEquals(20f, AimArbiter.pitch(0f));
        AimArbiter.clear();
        assertFalse(GrimRotation.isLocked());
        assertEquals(90f, AimArbiter.yaw(90f));
    }

    @Test
    void theInstantAimsWithoutAPlayerTouchNoLock() {
        AimArbiter.request(mine, AimArbiter.SPEEDMINE, 1f, 1f);
        AimArbiter.sendNow(5f, 6f);
        AimArbiter.sendSilent(7f, 8f);
        AimArbiter.silent(AimArbiter.AUTO_EXP, 9f, 10f);
        assertSame(mine, GrimRotation.current().owner());
        assertEquals(AimArbiter.SPEEDMINE, GrimRotation.current().priority());
        assertEquals(1f, GrimRotation.current().yaw());
    }

    @Test
    void inNcpGrimRotationStaysEmpty() {
        AntiCheat.INSTANCE.mode.set(AntiCheat.Mode.NCP);
        AimArbiter.request(aura, AimArbiter.KILL_AURA, 10f, 20f);
        assertNull(GrimRotation.current());
        assertArrayEquals(new float[]{10f, 20f}, AimArbiter.current());
    }
}
