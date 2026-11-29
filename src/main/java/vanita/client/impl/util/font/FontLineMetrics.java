package vanita.client.impl.util.font;

/** Logical primary-font metrics normalized to GUI units. */
public record FontLineMetrics(float ascent, float descent, float leading) {
    public int height() {
        return (int) Math.ceil(ascent + descent + leading);
    }

    /** Minecraft anchors glyph baselines seven units below its supplied draw origin. */
    public float drawOffset() {
        return ascent - 7.0f;
    }
}
