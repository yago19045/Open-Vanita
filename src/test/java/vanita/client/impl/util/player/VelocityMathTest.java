package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VelocityMathTest {

    @Test
    void cancelsOnlyWhenBothAreZero() {
        assertTrue(VelocityMath.cancels(0, 0));
        assertFalse(VelocityMath.cancels(0, 10));
        assertFalse(VelocityMath.cancels(10, 0));
    }

    @Test
    void factorIsAClampedShare() {
        assertEquals(0.0, VelocityMath.factor(0));
        assertEquals(0.5, VelocityMath.factor(50));
        assertEquals(1.0, VelocityMath.factor(100));
        assertEquals(0.0, VelocityMath.factor(-5));
        assertEquals(1.0, VelocityMath.factor(150));
    }

    @Test
    void nudgedPitchAlwaysDiffers() {
        for (float pitch : new float[]{-90f, -45f, 0f, 45f, 90f}) {
            float nudged = VelocityMath.nudgePitch(pitch);
            assertNotEquals(pitch, nudged);
            assertEquals(VelocityMath.PITCH_NUDGE, Math.abs(nudged - pitch), 1e-6);
        }
    }

    @Test
    void nudgedPitchStaysInRange() {
        assertTrue(VelocityMath.nudgePitch(90f) <= 90f);
        assertTrue(VelocityMath.nudgePitch(-90f) >= -90f);
    }
}
