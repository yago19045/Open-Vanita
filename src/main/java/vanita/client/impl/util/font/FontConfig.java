package vanita.client.impl.util.font;

/** Immutable font settings captured for one render pass. */
public record FontConfig(
        String family,
        int size,
        FontStyle style,
        boolean antiAlias,
        int xOffset,
        int yOffset,
        int widthOffset,
        int heightOffset,
        ShadowMode shadowMode,
        float shadowOffset,
        int guiScale
) {

    public FontConfig(String family, int size, FontStyle style, int xOffset, int yOffset,
                      int widthOffset, int heightOffset, ShadowMode shadowMode, float shadowOffset, int guiScale) {
        this(family, size, style, true, xOffset, yOffset, widthOffset, heightOffset, shadowMode, shadowOffset, guiScale);
    }

    public boolean sameRaster(FontConfig other) {
        return other != null && java.util.Objects.equals(family, other.family)
                && size == other.size && style == other.style
                && antiAlias == other.antiAlias && guiScale == other.guiScale;
    }

    public float effectiveShadowOffset() {
        return switch (shadowMode) {
            case None -> 0.0f;
            case Default -> 1.0f;
            case Custom -> shadowOffset;
        };
    }
}
