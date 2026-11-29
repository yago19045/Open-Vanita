package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PearlPhysicsTest {

    private static final double EPS = 1e-9;

    @Test
    void launchIsThePowerAlongTheLook() {
        assertArrayEquals(new double[]{0, 0, 1.5}, PearlPhysics.launch(0f, 0f), EPS);
        assertArrayEquals(new double[]{0, -1.5, 0}, PearlPhysics.launch(0f, 90f), EPS);
        assertArrayEquals(new double[]{-1.5, 0, 0}, PearlPhysics.launch(90f, 0f), EPS);
    }

    @Test
    void modernAppliesGravityAndDragBeforeMoving() {
        double[] vel = {0, 0, 1.5};
        double[] move = PearlPhysics.step(vel, true);
        assertArrayEquals(new double[]{0, -0.03 * 0.99, 1.5 * 0.99}, move, EPS);
        assertArrayEquals(move, vel, EPS);
    }

    @Test
    void legacyMovesFirstThenSlows() {
        double[] vel = {0, 0, 1.5};
        double[] move = PearlPhysics.step(vel, false);
        assertArrayEquals(new double[]{0, 0, 1.5}, move, EPS);
        assertArrayEquals(new double[]{0, -0.03, 1.5 * 0.99}, vel, EPS);
    }

    @Test
    void afterAddsUpTheSteps() {
        assertArrayEquals(new double[]{1.5 * 0.99, -0.03 * 0.99}, PearlPhysics.after(0f, 1, true), EPS);
        assertArrayEquals(new double[]{1.5, 0}, PearlPhysics.after(0f, 1, false), EPS);
        assertArrayEquals(new double[]{0, 0}, PearlPhysics.after(30f, 0, true), EPS);
    }

    @Test
    void landingPitchFindsTheThrowThatMadeTheLanding() {
        for (boolean modern : new boolean[]{true, false}) {
            for (float pitch : new float[]{-30f, 10f, 45f, 80f}) {
                double[] landing = PearlPhysics.after(pitch, 3, modern);
                float found = PearlPhysics.landingPitch(landing[0], landing[1], 0.01, modern);
                assertEquals(pitch, found, 0.01, "pitch=" + pitch + " modern=" + modern);
            }
        }
    }

    @Test
    void landingPitchEndsATickAtTheDistance() {
        // Next to a wall: 0.2 away and about 1.4 down lands after one steep tick.
        for (boolean modern : new boolean[]{true, false}) {
            float pitch = PearlPhysics.landingPitch(0.2, -1.42, 0.3, modern);
            assertFalse(Float.isNaN(pitch), "modern=" + modern);
            double[] landing = PearlPhysics.after(pitch, 1, modern);
            assertEquals(0.2, landing[0], 1e-4);
            assertEquals(-1.42, landing[1], 0.3);
        }
    }

    @Test
    void outOfReachHasNoPitch() {
        assertTrue(Float.isNaN(PearlPhysics.landingPitch(40.0, -1.4, 0.3, true)));
        assertTrue(Float.isNaN(PearlPhysics.landingPitch(2.0, 60.0, 0.3, true)));
    }
}
