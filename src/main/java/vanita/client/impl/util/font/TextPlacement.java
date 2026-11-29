package vanita.client.impl.util.font;

import org.joml.Matrix3x2fc;

/** Picks the atlas resolution for a run of text. The shader takes it from there, at any position and scale. */
public final class TextPlacement {
    /** Atlas pixels per screen pixel at the GUI's own scale: closest to Future's text per atlas page spent. */
    private static final int BASE_DENSITY = 3;
    /** Below this many atlas pixels per screen pixel, enlarged text starts to show the atlas. */
    private static final int MIN_DENSITY = 2;
    /** Enlarged text doubles the atlas at most this far: past it, a raster costs more than the sharpness it gives. */
    private static final int MAX_DENSITY_STEPS = 2;
    /** FontTexture pages are 256 pixels wide and a glyph can't span two; this leaves room for wide glyphs and padding. */
    public static final float MAX_FONT_PIXELS = 200.0f;

    private TextPlacement() {
    }

    /** Screen pixels per font unit under {@code pose}. */
    public static float effectiveScale(Matrix3x2fc pose, int guiScale) {
        float x = (float) Math.hypot(pose.m00(), pose.m01());
        float y = (float) Math.hypot(pose.m10(), pose.m11());
        return Math.max(x, y) * guiScale;
    }

    /** Atlas pixels per GUI unit for text at the GUI's own scale, in a font of the configured {@code fontSize}. */
    public static float baseOversample(int guiScale, int fontSize) {
        return oversample(0, guiScale, fontSize);
    }

    /** Atlas pixels per GUI unit for text reaching the screen at {@code effective}, from only a few fixed sizes. */
    public static float oversample(float effective, int guiScale, int fontSize) {
        float oversample = BASE_DENSITY * Math.max(1, guiScale);
        for (int step = 0; step < MAX_DENSITY_STEPS && oversample < MIN_DENSITY * effective; step++) {
            oversample *= 2;
        }
        return Math.min(oversample, MAX_FONT_PIXELS / (Math.max(1, fontSize) / 2.0f));
    }

    /**
     * A shadow or bold stroke in GUI units: about one screen pixel at a normal GUI scale, as a font this fine wants.
     * The vanilla one GUI unit was made for block letters, and on these it reads as a second, heavier copy.
     */
    public static float effectOffset(int guiScale) {
        int scale = Math.max(1, guiScale);
        return (float) Math.max(1, Math.round(scale / 2.0f)) / scale;
    }
}
