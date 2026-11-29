package vanita.client.impl.util.camera;

/** Pure camera math shared by Freelook and Freecam, so both feel exactly like vanilla's mouse look. */
public final class CameraMath {

    /** Entity.turn's degrees per mouse unit. */
    public static final float TURN_SCALE = 0.15f;

    private CameraMath() {}

    public static float clampPitch(float pitch) {
        return Math.max(-90f, Math.min(90f, pitch));
    }

    /** Entity.turn's arithmetic: returns {yaw, pitch} after a mouse move of (dx, dy). */
    public static float[] turn(float yaw, float pitch, double dx, double dy) {
        return new float[]{yaw + (float) dx * TURN_SCALE, clampPitch(pitch + (float) dy * TURN_SCALE)};
    }

    /**
     * World offset {x, y, z} for a flying camera. forward, strafe (left positive) and up are each
     * -1, 0 or 1; the horizontal part is normalised so diagonals are not faster. Yaw follows
     * Minecraft's convention: 0 looks towards +Z, 90 towards -X.
     */
    public static double[] flyOffset(float forward, float strafe, float up, float yawDegrees, double blocksPerSecond, double seconds) {
        double distance = blocksPerSecond * seconds;
        double length = Math.sqrt(forward * forward + strafe * strafe);
        double f = length > 0 ? forward / length : 0;
        double s = length > 0 ? strafe / length : 0;
        double yaw = Math.toRadians(yawDegrees);
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        double x = s * cos - f * sin;
        double z = f * cos + s * sin;
        return new double[]{x * distance, up * distance, z * distance};
    }
}
