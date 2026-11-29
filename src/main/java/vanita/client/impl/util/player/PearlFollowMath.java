package vanita.client.impl.util.player;

/** Where PearlFollow aims and which pearl you are looking at. Pure: no Minecraft. */
public final class PearlFollowMath {

    private PearlFollowMath() {}

    /** {x, z} of the landing moved {@code distance} blocks towards you, never past you. */
    public static double[] offset(double landingX, double landingZ, double fromX, double fromZ, double distance) {
        double dx = fromX - landingX;
        double dz = fromZ - landingZ;
        double length = Math.hypot(dx, dz);
        if (length < 1.0e-6) return new double[]{landingX, landingZ};
        double move = Math.min(distance, length) / length;
        return new double[]{landingX + dx * move, landingZ + dz * move};
    }

    /** Degrees between two directions; 180 when either has no length. */
    public static double angle(double ax, double ay, double az, double bx, double by, double bz) {
        double lengths = Math.sqrt((ax * ax + ay * ay + az * az) * (bx * bx + by * by + bz * bz));
        if (lengths < 1.0e-9) return 180.0;
        double cos = (ax * bx + ay * by + az * bz) / lengths;
        return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, cos))));
    }
}
