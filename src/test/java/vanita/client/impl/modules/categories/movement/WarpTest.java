package vanita.client.impl.modules.categories.movement;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WarpTest {

    @Test
    void boostsOnlyWhileMovingWithChargeLeft() {
        assertEquals(3, Warp.plainRate(true, 5, false, 3));
        assertEquals(3, Warp.plainRate(true, 1, false, 3));
    }

    @Test
    void standingEmptyOrSetBackRunsAtNormalSpeed() {
        assertEquals(1, Warp.plainRate(false, 5, false, 3));
        assertEquals(1, Warp.plainRate(true, 0, false, 3));
        assertEquals(1, Warp.plainRate(true, 5, true, 3));
    }
}
