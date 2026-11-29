package vanita.client.impl.util.render;

/**
 * Ambience's Gamma brightness, as the values uploaded to the lightmap shader. In 1.21.11 the shader mixed the block
 * light towards AmbientColor (white outside the End flash) by AmbientLightFactor, so raising the factor put a floor
 * of ambient light under every block and sky level. 26.3's lightmap has no such factor, so Pipelines'
 * LIGHTMAP_FULLBRIGHT (lightmap_fullbright.fsh) reads {@link #ambientFloor} as AmbientFloor, at offset 24 of
 * vanilla's LightmapInfo, and mixes the ambient and block light towards white by it.
 */
public final class FullBrightLightmap {
    /**
     * BrightnessFactor under Ambience Gamma. Minecraft's brightness is a mix factor, not an unrestricted gamma
     * exponent: the ambient floor brightens instead, so lightning cannot reverse the brightness curve.
     */
    public static final float BRIGHTNESS = 1.0f;

    private FullBrightLightmap() {}

    /** The ambient light floor for a Gamma {@code strength} (1 to 100): 0 at 1, approaching 1 as it grows. */
    public static float ambientFloor(double strength) {
        double gamma = Double.isFinite(strength) ? Math.clamp(strength, 1.0, 100.0) : 1.0;
        return (float) (1.0 - 1.0 / gamma);
    }

    /** The AmbientLightFactor to upload: never below the floor, and a brighter vanilla value (the nether's) is kept. */
    public static float ambientLightFactor(float vanilla, double strength) {
        return Math.max(vanilla, ambientFloor(strength));
    }
}
