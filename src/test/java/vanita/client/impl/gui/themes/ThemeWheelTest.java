package vanita.client.impl.gui.themes;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThemeWheelTest {
    private static void settle(ThemeWheel wheel) {
        for (int i = 0; i < 120; i++) wheel.update(1f / 60f);
    }

    @Test
    void stepForward() {
        ThemeWheel wheel = new ThemeWheel(4, 0);
        wheel.step(1);
        settle(wheel);
        assertEquals(1, wheel.centre());
        assertTrue(wheel.settled());
    }

    @Test
    void stepBackWraps() {
        ThemeWheel wheel = new ThemeWheel(4, 0);
        wheel.step(-1);
        settle(wheel);
        assertEquals(3, wheel.centre());
    }

    @Test
    void offsetTakesTheShortWay() {
        ThemeWheel wheel = new ThemeWheel(4, 0);
        wheel.dragBy(3.9f);
        assertEquals(0.1f, wheel.offset(0), 1e-4);
        assertEquals(-0.9f, wheel.offset(3), 1e-4);
    }

    @Test
    void settlesWithinTwoSeconds() {
        ThemeWheel wheel = new ThemeWheel(4, 2);
        wheel.step(2);
        settle(wheel);
        assertEquals(4f, wheel.position(), 0.001f);
        assertEquals(0, wheel.centre());
    }

    @Test
    void releaseSnapsToNearest() {
        ThemeWheel wheel = new ThemeWheel(4, 0);
        wheel.dragBy(0.6f);
        wheel.release();
        settle(wheel);
        assertEquals(1, wheel.centre());
        assertEquals(1f, wheel.position(), 0.001f);
    }
}
