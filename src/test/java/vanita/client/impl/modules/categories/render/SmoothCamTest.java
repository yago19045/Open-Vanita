package vanita.client.impl.modules.categories.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SmoothCamTest {
    @Test
    void oneTickClosesSpeedOfTheGap() {
        assertEquals(8.0, SmoothCam.follow(0.0, 10.0, 0.8, 0.05), 1e-9);
    }

    @Test
    void frameRateDoesNotMatter() {
        double fast = 0.0;
        for (int i = 0; i < 12; i++) fast = SmoothCam.follow(fast, 10.0, 0.4, 0.1 / 12.0);
        double slow = SmoothCam.follow(0.0, 10.0, 0.4, 0.1);
        assertEquals(slow, fast, 1e-9);
    }

    @Test
    void fullSpeedIsInstant() {
        assertEquals(3.0, SmoothCam.follow(-5.0, 3.0, 1.0, 0.001), 0.0);
    }

    @Test
    void noTimeNoMove() {
        assertEquals(2.0, SmoothCam.follow(2.0, 9.0, 0.5, 0.0), 0.0);
    }
}
