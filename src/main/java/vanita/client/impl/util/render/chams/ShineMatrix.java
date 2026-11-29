package vanita.client.impl.util.render.chams;

import org.joml.Matrix4f;

/**
 * UV transform of the Shine texture: vanilla's glint transform, as Mio uses it with the armour glint,
 * {@code M = T(-x, y) · R_z(10°) · S(k)}. Pure: JOML only.
 */
public final class ShineMatrix {
    /** Vanilla's 10 degrees, as the float it uses. */
    public static final float ANGLE = 0.17453292f;

    private ShineMatrix() {}

    /** Mio's Spread 1..5: the armour glint scale (0.16) times 6.25 times its multiplier, which is the multiplier itself. */
    public static float scale(int spread) {
        return switch (spread) {
            case 2 -> 0.24f;
            case 3 -> 0.32f;
            case 4 -> 0.42f;
            case 5 -> 0.5f;
            default -> 0.16f;
        };
    }

    /**
     * Vanilla's moving offset: {@code t = ms × speed × 8}, x = (t mod 110000) / 110000 and y = (t mod 30000) / 30000.
     * At speed 0 (Static) it stands at {@code (progress, progress)}, progress in 0..1. Returned as {x, y}; x is negated
     * in the matrix.
     */
    public static float[] offset(long millis, double speed, double progress) {
        if (!(speed > 0)) return new float[]{(float) progress, (float) progress};
        long t = (long) (millis * speed * 8.0);
        return new float[]{(t % 110000L) / 110000f, (t % 30000L) / 30000f};
    }

    public static Matrix4f matrix(long millis, double speed, int spread, double progress) {
        float[] offset = offset(millis, speed, progress);
        return new Matrix4f().translation(-offset[0], offset[1], 0f).rotateZ(ANGLE).scale(scale(spread));
    }
}
