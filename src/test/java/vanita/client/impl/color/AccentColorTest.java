package vanita.client.impl.color;

import org.junit.jupiter.api.Test;

import java.awt.Color;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AccentColorTest {

    @Test
    void rainbowAtHueZeroIsPureRed() {
        Color c = AccentColor.rainbowAt(0f, 100, 100, 255);
        assertEquals(255, c.getRed());
        assertEquals(0, c.getGreen());
        assertEquals(0, c.getBlue());
    }

    @Test
    void rainbowAtHueOneThirdIsGreen() {
        Color c = AccentColor.rainbowAt(1f / 3f, 100, 100, 255);
        assertIntEquals(0, c.getRed(), 2);
        assertIntEquals(255, c.getGreen(), 2);
        assertIntEquals(0, c.getBlue(), 2);
    }

    @Test
    void rainbowAtHueTwoThirdsIsBlue() {
        Color c = AccentColor.rainbowAt(2f / 3f, 100, 100, 255);
        assertIntEquals(0, c.getRed(), 2);
        assertIntEquals(0, c.getGreen(), 2);
        assertIntEquals(255, c.getBlue(), 2);
    }

    @Test
    void rainbowAlphaIsPreservedExactly() {
        Color c = AccentColor.rainbowAt(0.42f, 80, 90, 137);
        assertEquals(137, c.getAlpha());
    }

    @Test
    void advanceHueForwardsByDeltaTimesSpeed() {
        // 0.5 + 1s * 0.1 hz = 0.6
        assertEquals(0.6f, AccentColor.advanceHue(0.5f, 1.0, 0.1f), 1e-5);
    }

    @Test
    void advanceHueWrapsBelowOne() {
        // 0.95 + 1s * 0.1 hz = 1.05 -> 0.05
        assertEquals(0.05f, AccentColor.advanceHue(0.95f, 1.0, 0.1f), 1e-5);
    }

    // Helper to widen assertEquals for ints to a tolerance. Renamed from
    // `assertEquals` because a local method with that name shadows the
    // static-imported JUnit `assertEquals` overloads regardless of arity
    // (JLS 6.4.1), which breaks the 2-arg and float 3-arg call sites above.
    private static void assertIntEquals(int expected, int actual, int tolerance) {
        if (Math.abs(expected - actual) > tolerance) {
            throw new AssertionError("expected " + expected + " ± " + tolerance + " but got " + actual);
        }
    }
}
