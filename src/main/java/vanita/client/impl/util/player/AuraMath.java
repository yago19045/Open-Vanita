package vanita.client.impl.util.player;

/** Where KillAura reaches and looks. Pure: no Minecraft. */
public final class AuraMath {
    /** The server sends the world time every 20 ticks. */
    private static final double TIME_PACKET_TICKS = 20.0;

    private AuraMath() {}

    /** The point of the box closest to (x, y, z); the point itself when it is inside. */
    public static double[] closestPoint(double x, double y, double z,
                                        double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        return new double[]{clamp(x, minX, maxX), clamp(y, minY, maxY), clamp(z, minZ, maxZ)};
    }

    /** From the eye to the closest point of the box; 0 inside it. The server measures reach the same way. */
    public static double boxDistance(double x, double y, double z,
                                     double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        double[] p = closestPoint(x, y, z, minX, minY, minZ, maxX, maxY, maxZ);
        double dx = x - p[0];
        double dy = y - p[1];
        double dz = z - p[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Attack charge in [0, 1], as vanilla's getAttackStrengthScale works it out, for an attack speed in hits per
     * second: the ticks since the last hit over the ticks a full hit takes.
     */
    public static float charge(int ticker, float adjust, double attackSpeed) {
        if (attackSpeed <= 0.0) return 0f;
        double delay = 20.0 / attackSpeed;
        return (float) clamp((ticker + adjust) / delay, 0.0, 1.0);
    }

    /** The attack speed with another item in the hand: the held item's flat bonus off, the other's on. */
    public static double swappedSpeed(double current, double heldBonus, double otherBonus) {
        return current - heldBonus + otherBonus;
    }

    /** How far apart two yaws are, the short way round, in [0, 180]. */
    public static float yawDistance(float a, float b) {
        return Math.abs(RotationMath.wrap(a - b));
    }

    /** Ticks per second from the time between two world time packets, in [0, 20]. */
    public static double tps(long intervalMs) {
        if (intervalMs <= 0) return 20.0;
        return clamp(TIME_PACKET_TICKS * 1000.0 / intervalMs, 0.0, 20.0);
    }

    private static double clamp(double v, double min, double max) {
        return v < min ? min : Math.min(v, max);
    }
}
