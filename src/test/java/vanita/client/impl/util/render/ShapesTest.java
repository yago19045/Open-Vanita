package vanita.client.impl.util.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShapesTest {

    /** Round means every mirror and the diagonal swap give the same coverage, for odd and even diameters. */
    @Test
    void discIsSymmetricOnEveryAxis() {
        for (int d = 1; d <= 24; d++) {
            for (int py = 0; py < d; py++) {
                for (int px = 0; px < d; px++) {
                    int c = Shapes.discCoverage(d, px, py);
                    assertEquals(c, Shapes.discCoverage(d, d - 1 - px, py), "x mirror d=" + d);
                    assertEquals(c, Shapes.discCoverage(d, px, d - 1 - py), "y mirror d=" + d);
                    assertEquals(c, Shapes.discCoverage(d, py, px), "diagonal d=" + d);
                }
            }
        }
    }

    @Test
    void discIsSolidInTheMiddleAndEmptyInTheCorners() {
        assertEquals(16, Shapes.discCoverage(9, 4, 4));
        assertEquals(16, Shapes.discCoverage(10, 4, 5));
        assertEquals(0, Shapes.discCoverage(10, 0, 0));
        assertTrue(Shapes.discCoverage(10, 0, 4) > 0);
    }
}
