package vanita.client.impl.util.render.chams;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShineMatrixTest {
    private static final float EPS = 1e-5f;

    @Test
    void offsetIsVanillaGlintTiming() {
        // t = 1000 x 1 x 8 = 8000: x = 8000 / 110000, y = 8000 / 30000.
        float[] offset = ShineMatrix.offset(1000, 1.0, 0.0);
        assertEquals(8000f / 110000f, offset[0], EPS);
        assertEquals(8000f / 30000f, offset[1], EPS);
        float[] wrapped = ShineMatrix.offset(30000 / 8 + 1000, 1.0, 0.0);
        assertEquals(8000f / 30000f, wrapped[1], EPS);
    }

    @Test
    void offsetStaysInTheUnitIntervalFarFromZero() {
        float[] far = ShineMatrix.offset(1_700_000_000_123L, 2.0, 0.0);
        assertTrue(far[0] >= 0f && far[0] < 1f);
        assertTrue(far[1] >= 0f && far[1] < 1f);
    }

    @Test
    void staticStandsAtTheProgress() {
        float[] offset = ShineMatrix.offset(123456, 0.0, 0.4);
        assertEquals(0.4f, offset[0], EPS);
        assertEquals(0.4f, offset[1], EPS);
        Vector3f origin = ShineMatrix.matrix(123456, 0.0, 1, 0.4).transformPosition(new Vector3f());
        assertEquals(-0.4f, origin.x, EPS);
        assertEquals(0.4f, origin.y, EPS);
    }

    @Test
    void spreadIsMiosMultiplier() {
        assertEquals(0.16f, ShineMatrix.scale(1), EPS);
        assertEquals(0.24f, ShineMatrix.scale(2), EPS);
        assertEquals(0.32f, ShineMatrix.scale(3), EPS);
        assertEquals(0.42f, ShineMatrix.scale(4), EPS);
        assertEquals(0.5f, ShineMatrix.scale(5), EPS);
        Vector3f u = ShineMatrix.matrix(0, 0.0, 5, 0.0).transformDirection(new Vector3f(1f, 0f, 0f));
        assertEquals(0.5f, u.length(), EPS);
    }

    @Test
    void uAxisIsRotatedTenDegrees() {
        Vector3f u = ShineMatrix.matrix(0, 0.0, 1, 0.0).transformDirection(new Vector3f(1f, 0f, 0f));
        assertEquals(10.0, Math.toDegrees(Math.atan2(u.y, u.x)), 1e-4);
    }
}
