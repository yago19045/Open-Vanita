package vanita.client.impl.util.camera;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CameraMathTest {

    private static final double EPS = 1e-9;

    @Test
    void pitchStopsAtStraightUpAndDown() {
        assertEquals(90f, CameraMath.clampPitch(120f));
        assertEquals(-90f, CameraMath.clampPitch(-95f));
        assertEquals(12.5f, CameraMath.clampPitch(12.5f));
    }

    @Test
    void turnMatchesVanillaSensitivityAndClampsPitch() {
        float[] turned = CameraMath.turn(10f, 80f, 100, 100);

        assertEquals(25f, turned[0], 1e-5f);
        assertEquals(90f, turned[1]);
    }

    @Test
    void forwardAtYawZeroGoesTowardsPositiveZ() {
        assertArrayEquals(new double[]{0, 0, 10}, CameraMath.flyOffset(1, 0, 0, 0f, 10, 1), EPS);
    }

    @Test
    void forwardAtYawNinetyGoesTowardsNegativeX() {
        assertArrayEquals(new double[]{-5, 0, 0}, CameraMath.flyOffset(1, 0, 0, 90f, 10, 0.5), EPS);
    }

    @Test
    void leftStrafeAtYawZeroGoesTowardsPositiveX() {
        assertArrayEquals(new double[]{2, 0, 0}, CameraMath.flyOffset(0, 1, 0, 0f, 2, 1), EPS);
    }

    @Test
    void diagonalIsNotFaster() {
        double[] offset = CameraMath.flyOffset(1, 1, 0, 0f, 10, 1);

        assertEquals(10, Math.hypot(offset[0], offset[2]), EPS);
    }

    @Test
    void verticalMovesAtFullSpeedAndIdleStaysPut() {
        assertArrayEquals(new double[]{0, -3, 0}, CameraMath.flyOffset(0, 0, -1, 45f, 3, 1), EPS);
        assertArrayEquals(new double[]{0, 0, 0}, CameraMath.flyOffset(0, 0, 0, 45f, 3, 1), EPS);
    }
}
