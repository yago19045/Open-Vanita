package vanita.client.impl.modules.categories.movement;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FakeFlyTest {
    @Test
    void forwardKeepsTheYaw() {
        assertEquals(30f, FakeFly.keyYaw(30f, true, false, false, false), 1e-4f);
    }

    @Test
    void diagonalsTurnAnEighth() {
        assertEquals(-15f, FakeFly.keyYaw(30f, true, false, true, false), 1e-4f);
        assertEquals(75f, FakeFly.keyYaw(30f, true, false, false, true), 1e-4f);
    }

    @Test
    void backTurnsAroundWithinHalfATurn() {
        // 30 + 180 wraps to 30 - 180.
        assertEquals(-150f, FakeFly.keyYaw(30f, false, true, false, false), 1e-4f);
        assertEquals(-105f, FakeFly.keyYaw(30f, false, true, true, false), 1e-4f);
    }

    @Test
    void strafeTurnsAQuarter() {
        assertEquals(-60f, FakeFly.keyYaw(30f, false, false, true, false), 1e-4f);
        assertEquals(120f, FakeFly.keyYaw(30f, false, false, false, true), 1e-4f);
    }

    @Test
    void theYawStaysNearAWoundUpBase() {
        assertEquals(720f + 90f, FakeFly.keyYaw(720f, false, false, false, true), 1e-4f);
    }
}
