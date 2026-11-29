package vanita.client.impl.gui.splash;

/**
 * The choreography of the boot splash: how far along each part is {@code t} ms after the intro started. Pure
 * functions of time, so every frame rate shows the same frame at the same moment.
 *
 * <pre>
 * 0:00         the dark blue background, alone
 * 0:01         the moon fades in at the centre, growing a touch; its blue glow blooms just after
 * 0:02 - 0:03  the moon moves left to make room and "Vanita" fades in beside it; then text and glow breathe
 * 0:04         the earliest the overlay fades out (it waits for loading too), onto the title screen
 * </pre>
 */
public final class SplashTimeline {
    public static final long MOON_IN = 1_000, MOON_IN_MS = 1_000;
    public static final long GLOW_IN = 1_200, GLOW_IN_MS = 1_200;
    /** The text comes in once the moon is mostly out of its way, so it never shows over the moon. */
    public static final long SLIDE = 2_000, SLIDE_MS = 700;
    public static final long TEXT_IN = 2_300, TEXT_IN_MS = 700;
    /** The overlay holds at least this long: the intro always plays to the end. */
    public static final long INTRO_MS = 4_000;
    public static final long FADE_OUT_MS = 1_000;
    /** One breath of the text and glow, which start once the text is fully in. */
    public static final long BREATH_MS = 3_000;
    /** The progress line comes in only when loading outlasts the intro. */
    public static final long BAR_IN = 4_500, BAR_IN_MS = 500;

    /** How much the moon grows into place, and how much the whole splash grows while it fades out. */
    private static final float MOON_GROWTH = 0.1f, EXIT_ZOOM = 0.05f;

    private SplashTimeline() {}

    public static float moonAlpha(long t) {
        return smoothstep(progress(t, MOON_IN, MOON_IN_MS));
    }

    public static float moonScale(long t) {
        return 1 - MOON_GROWTH * (1 - easeOutCubic(progress(t, MOON_IN, MOON_IN_MS)));
    }

    /** The moon's glow and halo. */
    public static float glow(long t) {
        return smoothstep(progress(t, GLOW_IN, GLOW_IN_MS)) * lerp(breath(t), 0.6f, 1);
    }

    /** 0 with the moon alone at the centre, 1 with it at the left of the moon-and-text lockup. */
    public static float slide(long t) {
        return easeInOutCubic(progress(t, SLIDE, SLIDE_MS));
    }

    public static float textAlpha(long t) {
        return smoothstep(progress(t, TEXT_IN, TEXT_IN_MS)) * lerp(breath(t), 0.85f, 1);
    }

    /** The glow behind the text, which breathes deeper than the letters. */
    public static float textGlow(long t) {
        return smoothstep(progress(t, TEXT_IN, TEXT_IN_MS)) * lerp(breath(t), 0.5f, 1);
    }

    /** 1 where the text starts (a little to the right, following the moon in), 0 in place. */
    public static float textOffset(long t) {
        return 1 - easeOutCubic(progress(t, TEXT_IN, TEXT_IN_MS));
    }

    public static float textScale(long t) {
        return lerp(breath(t), 0.985f, 1);
    }

    /**
     * 1 until the text is in, then down to 0 and back every {@link #BREATH_MS}. A cosine from its crest: it leaves 1
     * with no slope, so nothing jumps when the breathing starts.
     */
    public static float breath(long t) {
        long since = t - (TEXT_IN + TEXT_IN_MS);
        if (since <= 0) return 1;
        return 0.5f + 0.5f * (float) Math.cos(2 * Math.PI * (since % BREATH_MS) / BREATH_MS);
    }

    /** The progress line, by the intro time; frozen at the start of the fade out by the caller. */
    public static float barAlpha(long t) {
        return smoothstep(progress(t, BAR_IN, BAR_IN_MS));
    }

    public static boolean introPlayed(long t) {
        return t >= INTRO_MS;
    }

    /** The whole overlay's opacity {@code sinceFadeOut} ms into the fade out; negative before it starts. */
    public static float overlayAlpha(long sinceFadeOut) {
        if (sinceFadeOut < 0) return 1;
        return 1 - smoothstep(progress(sinceFadeOut, 0, FADE_OUT_MS));
    }

    /** The scale of the splash about the screen centre: it drifts toward the viewer as it fades. */
    public static float exitZoom(long sinceFadeOut) {
        if (sinceFadeOut < 0) return 1;
        return 1 + EXIT_ZOOM * progress(sinceFadeOut, 0, FADE_OUT_MS);
    }

    public static boolean fadedOut(long sinceFadeOut) {
        return sinceFadeOut >= FADE_OUT_MS;
    }

    static float progress(long t, long start, long duration) {
        return Math.clamp((t - start) / (float) duration, 0f, 1f);
    }

    static float smoothstep(float x) {
        return x * x * (3 - 2 * x);
    }

    static float easeOutCubic(float x) {
        float inverse = 1 - x;
        return 1 - inverse * inverse * inverse;
    }

    static float easeInOutCubic(float x) {
        if (x < 0.5f) return 4 * x * x * x;
        float inverse = -2 * x + 2;
        return 1 - inverse * inverse * inverse / 2;
    }

    static float lerp(float t, float from, float to) {
        return from + (to - from) * t;
    }
}
