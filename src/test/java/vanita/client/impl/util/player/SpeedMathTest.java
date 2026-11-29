package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpeedMathTest {

    private static final double EPS = 1e-9;

    @Test
    void noInputNoMotion() {
        assertArrayEquals(new double[]{0, 0}, SpeedMath.direction(0f, 0f, 37f, 0.5), EPS);
    }

    @Test
    void forwardFollowsTheYaw() {
        // Yaw 0 faces south (+Z), yaw 90 faces west (-X).
        assertArrayEquals(new double[]{0, 1}, SpeedMath.direction(1f, 0f, 0f, 1.0), EPS);
        assertArrayEquals(new double[]{-1, 0}, SpeedMath.direction(1f, 0f, 90f, 1.0), EPS);
        assertArrayEquals(new double[]{0, -1}, SpeedMath.direction(-1f, 0f, 0f, 1.0), EPS);
    }

    @Test
    void strafeLeftFacingSouthGoesEast() {
        assertArrayEquals(new double[]{1, 0}, SpeedMath.direction(0f, 1f, 0f, 1.0), EPS);
        assertArrayEquals(new double[]{-1, 0}, SpeedMath.direction(0f, -1f, 0f, 1.0), EPS);
    }

    @Test
    void everyDirectionHasTheSameSpeed() {
        float[] values = {-1f, 0f, 1f};
        for (float forward : values) {
            for (float strafe : values) {
                if (forward == 0f && strafe == 0f) continue;
                double[] v = SpeedMath.direction(forward, strafe, 123f, 0.3);
                assertEquals(0.3, Math.hypot(v[0], v[1]), EPS, "forward=" + forward + " strafe=" + strafe);
            }
        }
    }

    @Test
    void scaledInputStillMovesDiagonally() {
        // Sneaking or using an item scales the keys to 0.3; the diagonal must survive it.
        double[] full = SpeedMath.direction(1f, 1f, 0f, 1.0);
        double[] scaled = SpeedMath.direction(0.3f, 0.3f, 0f, 1.0);
        assertArrayEquals(full, scaled, EPS);
        assertEquals(full[0], full[1], EPS);
    }

    @Test
    void potionsScaleTheSpeed() {
        assertEquals(0.2873, SpeedMath.potionSpeed(0.2873, -1, -1), EPS);
        assertEquals(0.2873 * 1.2, SpeedMath.potionSpeed(0.2873, 0, -1), EPS);
        assertEquals(0.2873 * 1.4, SpeedMath.potionSpeed(0.2873, 1, -1), EPS);
        assertEquals(0.2873 / 1.2, SpeedMath.potionSpeed(0.2873, -1, 0), EPS);
        assertEquals(0.2873, SpeedMath.potionSpeed(0.2873, 0, 0), EPS);
    }

    @Test
    void jumpBoostRaisesTheJump() {
        assertEquals(0.4, SpeedMath.jumpHeight(0.4, -1), EPS);
        assertEquals(0.5, SpeedMath.jumpHeight(0.4, 0), EPS);
        assertEquals(0.6, SpeedMath.jumpHeight(0.4, 1), EPS);
    }
}
