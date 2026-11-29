package vanita.client.impl.util.player;

/** The numbers behind Speed. Pure: no Minecraft. An amplifier of -1 means the effect is absent. */
public final class SpeedMath {
    /** NCP's base walking speed per tick, sprinting. */
    public static final double BASE_SPEED = 0.2873;

    private SpeedMath() {}

    /**
     * The horizontal motion {x, z} for the keys held and the yaw, always {@code speed} long: a diagonal is turned
     * into a 45° forward move instead of adding up. {@code strafe} is positive to the left, as in the client input.
     */
    public static double[] direction(float forward, float strafe, float yaw, double speed) {
        if (forward == 0f && strafe == 0f) return new double[]{0, 0};
        if (forward != 0f) {
            if (strafe > 0f) yaw += forward > 0f ? -45f : 45f;
            else if (strafe < 0f) yaw += forward > 0f ? 45f : -45f;
            strafe = 0f;
            forward = Math.signum(forward);
        } else {
            strafe = Math.signum(strafe);
        }
        double rad = Math.toRadians(yaw + 90f);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        return new double[]{
                forward * speed * cos + strafe * speed * sin,
                forward * speed * sin - strafe * speed * cos
        };
    }

    /** Speed adds 20% per level, Slowness divides by the same. */
    public static double potionSpeed(double speed, int speedAmplifier, int slownessAmplifier) {
        if (speedAmplifier >= 0) speed *= 1.0 + 0.2 * (speedAmplifier + 1);
        if (slownessAmplifier >= 0) speed /= 1.0 + 0.2 * (slownessAmplifier + 1);
        return speed;
    }

    /** Jump Boost adds 0.1 per level to the jump's upward motion. */
    public static double jumpHeight(double jump, int jumpBoostAmplifier) {
        return jumpBoostAmplifier >= 0 ? jump + 0.1 * (jumpBoostAmplifier + 1) : jump;
    }
}
