package vanita.client.impl.util.render.chams;

/**
 * The Chams of one target this frame: final ARGB colours (fade and friend colour already applied),
 * wireframe width, XQZ opacity and switches. Pure: no Minecraft.
 *
 * @param shine   colour of the Shine pass; its alpha carries the Strength
 * @param opacity alpha of the model drawn through walls (XQZ), 0..1
 */
public record ChamsStyle(int fill, int line, int shine, float lineWidth, float opacity, int flags) {
    /** The entity's own model is drawn. */
    public static final int MODEL = 1;
    /** The entity's own model is drawn again through walls, at {@link #opacity}. */
    public static final int XQZ = 2;
    public static final int BLEND = 8;
    public static final int SHINE = 16;
    public static final int BLOOM = 32;
    /** The second skin layer (hat, jacket, sleeves, pants) is part of the Chams. */
    public static final int EXTRA = 64;

    public boolean has(int flag) {
        return (flags & flag) != 0;
    }

    /** {@code argb} with its alpha multiplied by {@code factor}, clamped to 0..1. */
    public static int fadeAlpha(int argb, float factor) {
        float f = Math.clamp(factor, 0f, 1f);
        int alpha = Math.round((argb >>> 24) * f);
        return (alpha << 24) | (argb & 0xFFFFFF);
    }

    /** The alpha of {@code argb} with the RGB of {@code rgbSource}. */
    public static int recolor(int argb, int rgbSource) {
        return (argb & 0xFF000000) | (rgbSource & 0xFFFFFF);
    }

    /**
     * Shine colour for the vertex, the way vanilla's glint takes it: the RGB of {@code argb} (its alpha is not used)
     * and {@code strength}, clamped to 0..1, in the alpha.
     */
    public static int shine(int argb, float strength) {
        int alpha = Math.round(Math.clamp(strength, 0f, 1f) * 255f);
        return (alpha << 24) | (argb & 0xFFFFFF);
    }

    /** White at {@link #opacity}: the tint of the model drawn through walls. */
    public int xqzColor() {
        return (Math.round(Math.clamp(opacity, 0f, 1f) * 255f) << 24) | 0xFFFFFF;
    }

    /**
     * Index into Pipelines.CHAMS_FILL. As in Mio, the Chams always show through walls and both sides of every face:
     * bit 2 (no depth test) is always set and bit 1 (culling) never; bit 4 is Blend.
     */
    public static int pipelineIndex(int flags) {
        return 2 | ((flags & BLEND) != 0 ? 4 : 0);
    }
}
