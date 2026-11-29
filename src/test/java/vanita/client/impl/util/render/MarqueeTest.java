package vanita.client.impl.util.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MarqueeTest {

    @Test
    void waitsSlidesToTheEndWaitsAndSlidesBack() {
        // 30 units over: one second each way at 30/s.
        assertEquals(0f, Marquee.offset(0, 30), 1e-4);
        assertEquals(0f, Marquee.offset(1499, 30), 1e-4);
        assertEquals(15f, Marquee.offset(2000, 30), 1e-4);
        assertEquals(30f, Marquee.offset(2500, 30), 1e-4);
        assertEquals(30f, Marquee.offset(3999, 30), 1e-4);
        assertEquals(15f, Marquee.offset(4500, 30), 1e-4);
        assertEquals(0f, Marquee.offset(5000, 30), 1e-4);
    }

    @Test
    void loopsAndLeavesFittingTextAlone() {
        assertEquals(Marquee.offset(2000, 30), Marquee.offset(2000 + 5000, 30), 1e-4);
        assertEquals(0f, Marquee.offset(2000, 0), 1e-4);
        assertEquals(0f, Marquee.offset(2000, -5), 1e-4);
    }
}
