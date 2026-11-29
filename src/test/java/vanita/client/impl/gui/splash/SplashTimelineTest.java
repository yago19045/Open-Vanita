package vanita.client.impl.gui.splash;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SplashTimelineTest {
    private static final long TEXT_DONE = SplashTimeline.TEXT_IN + SplashTimeline.TEXT_IN_MS;

    @Test
    void theFirstSecondIsTheBackgroundAlone() {
        for (long t = 0; t < 1_000; t += 10) {
            assertEquals(0, SplashTimeline.moonAlpha(t));
            assertEquals(0, SplashTimeline.glow(t));
            assertEquals(0, SplashTimeline.textAlpha(t));
            assertEquals(0, SplashTimeline.textGlow(t));
        }
    }

    @Test
    void theMoonIsInAtTwoSecondsAndTheTextAtThree() {
        assertEquals(1, SplashTimeline.moonAlpha(2_000), 1e-6);
        assertEquals(1, SplashTimeline.moonScale(2_000), 1e-6);
        assertEquals(0, SplashTimeline.textAlpha(2_000), 1e-6);
        assertEquals(0, SplashTimeline.slide(2_000), 1e-6);

        assertEquals(3_000, TEXT_DONE);
        assertEquals(1, SplashTimeline.textAlpha(3_000), 1e-6);
        assertEquals(0, SplashTimeline.textOffset(3_000), 1e-6);
        assertEquals(1, SplashTimeline.slide(3_000), 1e-6);
        assertEquals(1, SplashTimeline.glow(3_000), 1e-6);
    }

    @Test
    void theFadeInsOnlyEverRise() {
        float moon = 0, text = 0, slide = 0, scale = 0;
        for (long t = 0; t <= TEXT_DONE; t++) {
            assertTrue(SplashTimeline.moonAlpha(t) >= moon);
            assertTrue(SplashTimeline.textAlpha(t) >= text);
            assertTrue(SplashTimeline.slide(t) >= slide);
            assertTrue(SplashTimeline.moonScale(t) >= scale);
            moon = SplashTimeline.moonAlpha(t);
            text = SplashTimeline.textAlpha(t);
            slide = SplashTimeline.slide(t);
            scale = SplashTimeline.moonScale(t);
        }
    }

    @Test
    void theBreathingStartsWithoutAJumpAndStaysSubtle() {
        assertEquals(1, SplashTimeline.breath(TEXT_DONE), 1e-6);
        assertEquals(1, SplashTimeline.breath(TEXT_DONE + 16), 1e-3);
        assertEquals(0, SplashTimeline.breath(TEXT_DONE + SplashTimeline.BREATH_MS / 2), 1e-6);
        assertEquals(1, SplashTimeline.breath(TEXT_DONE + SplashTimeline.BREATH_MS), 1e-6);

        long exhale = TEXT_DONE + SplashTimeline.BREATH_MS / 2;
        assertEquals(0.85f, SplashTimeline.textAlpha(exhale), 1e-6);
        assertEquals(0.985f, SplashTimeline.textScale(exhale), 1e-6);
        assertEquals(0.6f, SplashTimeline.glow(exhale), 1e-6);
    }

    @Test
    void theOverlayHoldsForFourSecondsThenFadesOutInOne() {
        assertFalse(SplashTimeline.introPlayed(3_999));
        assertTrue(SplashTimeline.introPlayed(4_000));

        assertEquals(1, SplashTimeline.overlayAlpha(-1));
        assertEquals(1, SplashTimeline.overlayAlpha(0));
        assertEquals(0.5f, SplashTimeline.overlayAlpha(500), 1e-6);
        assertEquals(0, SplashTimeline.overlayAlpha(1_000));
        assertEquals(1, SplashTimeline.exitZoom(-1));
        assertTrue(SplashTimeline.exitZoom(1_000) > SplashTimeline.exitZoom(500));
        assertFalse(SplashTimeline.fadedOut(-1));
        assertFalse(SplashTimeline.fadedOut(999));
        assertTrue(SplashTimeline.fadedOut(1_000));
    }

    @Test
    void theProgressLineIsOnlyForALoadThatOutlastsTheIntro() {
        assertEquals(0, SplashTimeline.barAlpha(SplashTimeline.INTRO_MS));
        assertEquals(0, SplashTimeline.barAlpha(4_500));
        assertEquals(1, SplashTimeline.barAlpha(5_000), 1e-6);
    }
}
