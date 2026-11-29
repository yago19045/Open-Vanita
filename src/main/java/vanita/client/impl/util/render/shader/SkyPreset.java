package vanita.client.impl.util.render.shader;

/**
 * The sky shaders Skybox can draw, one fragment shader each in assets/vanita/shaders/post/sky/. They are Mio's sky
 * shaders: screen-space, and each reads {@code u_Mouse} its own way, so the camera is handed over per preset.
 * No Minecraft types here, so the maths can be tested on its own.
 */
public enum SkyPreset {
    Aurora("aurora", Mouse.AURORA),
    BlurpleAurora("blurple_aurora", Mouse.NONE),
    RainbowAurora("rainbow_aurora", Mouse.NONE),
    CrimsonAurora("crimson_aurora", Mouse.NONE),
    PoisonFog("poison_fog", Mouse.NONE),
    GalacticNebula("galactic_nebula", Mouse.NEBULA),
    VolcanicNebula("volcanic_nebula", Mouse.NEBULA),
    Atmosphere("atmosphere", Mouse.NONE),
    RedPurple("red_purple", Mouse.NONE),
    Clouds("clouds", Mouse.UNITS),
    Fractal("fractal", Mouse.NONE);

    /** The {@code u_Mouse} a shader needs to sit at its own rest view; the camera is not read through it. */
    public enum Mouse {
        /** Not at all. */
        NONE,
        /** Added to the screen position: zero is the rest view. */
        UNITS,
        /** {@code u_Mouse / u_Resolution - 0.5} is the view's yaw and pitch: the middle of the target is the rest view. */
        AURORA,
        /** {@code 0.5 + 2 * u_Mouse / u_Resolution} is a rotation of the view: zero is the rest view. */
        NEBULA
    }

    private final String file;
    private final Mouse mouse;

    SkyPreset(String file, Mouse mouse) {
        this.file = file;
        this.mouse = mouse;
    }

    /** The shader's name under assets/vanita/shaders/post/sky/, without the extension. */
    public String file() {
        return file;
    }

    public Mouse mouse() {
        return mouse;
    }

    /** The {@code u_Mouse} that leaves the shader's view as it was written, in the target's pixels. */
    public float[] rest(float width, float height) {
        return mouse == Mouse.AURORA ? new float[]{width / 2f, height / 2f} : new float[]{0f, 0f};
    }

    /**
     * How far the camera has turned, in pixels of a target {@code height} tall, for a vertical field of view of
     * {@code fovDegrees}. The shaders add it to the pixel they shade, so the sky stays where it is in the world:
     * turning right pushes the sky left and looking up pushes it down. {@code parallax} 1 is exactly the world,
     * less lets the sky lag behind, 0 pins it to the screen. {@code yaw} and {@code pitch} are Minecraft's
     * (degrees, pitch negative looking up).
     */
    public static float[] pan(float yaw, float pitch, float fovDegrees, float height, float parallax) {
        float pixelsPerRadian = height / (2f * (float) Math.tan(Math.toRadians(fovDegrees) / 2.0));
        return new float[]{
                (float) Math.toRadians(yaw) * pixelsPerRadian * parallax,
                0f - (float) Math.toRadians(pitch) * pixelsPerRadian * parallax};
    }
}
