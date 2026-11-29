package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RotationMathTest {

    @Test
    void rotationFollowsMinecraftAngles() {
        // Yaw 0 looks at +Z, 90 at -X, -90 at +X; pitch 90 looks straight down.
        assertArrayEquals(new float[]{0f, 0f}, RotationMath.rotation(0, 0, 0, 0, 0, 5), 1e-4f);
        assertArrayEquals(new float[]{90f, 0f}, RotationMath.rotation(0, 0, 0, -5, 0, 0), 1e-4f);
        assertArrayEquals(new float[]{-90f, 0f}, RotationMath.rotation(0, 0, 0, 5, 0, 0), 1e-4f);
        assertEquals(90f, RotationMath.rotation(0, 1, 0, 0, 0, 0)[1], 1e-4f);
        assertEquals(45f, RotationMath.rotation(0, 1, 0, 0, 0, 1)[1], 1e-4f);
    }

    @Test
    void yawIsWrapped() {
        // Straight north (-Z) is -180 as in Mth.wrapDegrees: [-180, 180), never 270.
        assertEquals(-180f, RotationMath.rotation(0, 0, 0, 0, 0, -5)[0], 1e-4f);
        assertEquals(-45f, RotationMath.wrap(315f), 1e-4f);
        assertEquals(170f, RotationMath.wrap(-190f), 1e-4f);
    }

    @Test
    void gcdSnapTurnsInWholeMouseSteps() {
        double sens = 0.5;
        double step = RotationMath.mouseStep(sens);
        assertEquals(Math.pow(0.5, 3) * 1.2, step, 1e-9);
        float snapped = RotationMath.gcdSnap(10f, 47.3f, sens);
        double steps = (snapped - 10f) / step;
        assertEquals(Math.round(steps), steps, 1e-3);
        assertEquals(47.3f, snapped, step / 2 + 1e-4);
        // The short way round: from 170 to -170 is +20, not -340.
        float across = RotationMath.gcdSnap(170f, -170f, sens);
        assertEquals(190f, across, step / 2 + 1e-4);
        // No turn stays put.
        assertEquals(33f, RotationMath.gcdSnap(33f, 33f, sens), 1e-6);
    }
}
