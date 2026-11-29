package vanita.client.impl.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlassBlurTest {
    @Test
    void noRadiusNoInsets() {
        assertEquals(0, GlassBlur.insets(0).length);
    }

    @Test
    void fourPixelCorner() {
        assertArrayEquals(new int[] {2, 1, 0, 0}, GlassBlur.insets(4));
    }

    @Test
    void insetsNeverGrowTowardTheMiddle() {
        int[] in = GlassBlur.insets(12);
        for (int k = 1; k < in.length; k++) assertTrue(in[k] <= in[k - 1]);
        assertTrue(in[0] < 12);
    }
}
