package vanita.client.impl.util.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EasingTest {
    @Test
    void everyCurveStartsAtZeroAndEndsAtOne() {
        for (Easing easing : Easing.values()) {
            assertEquals(0.0, easing.apply(0.0), 1e-9, easing.name());
            assertEquals(1.0, easing.apply(1.0), 1e-9, easing.name());
        }
    }

    @Test
    void everyCurveOnlyGoesUp() {
        for (Easing easing : Easing.values()) {
            double last = easing.apply(0.0);
            for (int i = 1; i <= 100; i++) {
                double value = easing.apply(i / 100.0);
                assertTrue(value >= last - 1e-9, easing.name() + " at " + i);
                last = value;
            }
        }
    }

    @Test
    void inOutCurvesMeetInTheMiddle() {
        assertEquals(0.5, Easing.QuadInOut.apply(0.5), 1e-9);
        assertEquals(0.5, Easing.CubicInOut.apply(0.5), 1e-9);
        assertEquals(0.5, Easing.QuartInOut.apply(0.5), 1e-9);
        assertEquals(0.5, Easing.QuintInOut.apply(0.5), 1e-9);
        assertEquals(0.5, Easing.SineInOut.apply(0.5), 1e-9);
    }
}
