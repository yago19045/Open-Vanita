package vanita.client.impl.util.render.chams;

/** Mio's Pop ghost over its life. Pure. */
public final class PopFade {
    private PopFade() {}

    /** {@code 1 - progress}; with Ease, {@code 1 - progress³}, which stays opaque longer. */
    public static float opacity(float progress, boolean ease) {
        float opacity = 1f - Math.clamp(progress, 0f, 1f);
        return ease ? (float) (1.0 - Math.pow(1f - opacity, 3.0)) : opacity;
    }

    /** The ghost's y: it moves {@code motion} blocks (negative sinks) as it fades out. */
    public static double y(double baseY, float opacity, double motion) {
        return baseY + (1f - opacity) * motion;
    }
}
