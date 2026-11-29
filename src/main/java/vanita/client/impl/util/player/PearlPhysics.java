package vanita.client.impl.util.player;

/**
 * An ender pearl's flight. Pure: no Minecraft. "Modern" is 1.21.2 and later (1.21.11 included): gravity and drag are
 * applied before the move each tick. Legacy servers move first and slow down after.
 * <p>
 * A pearl teleports its thrower to where it was when the tick that hits began, not to where it hits, so a throw lands
 * at the end of a whole tick of flight.
 */
public final class PearlPhysics {
    /** EnderpearlItem.PROJECTILE_SHOOT_POWER. */
    public static final double POWER = 1.5;
    public static final double GRAVITY = 0.03;
    public static final double DRAG = 0.99;
    /** Enough for a landing 8 blocks away; the random spread makes later ticks too loose to aim. */
    private static final int MAX_LANDING_TICKS = 10;

    private PearlPhysics() {}

    /** The velocity a throw starts with, ignoring the thrower's own movement and the random spread. */
    public static double[] launch(float yaw, float pitch) {
        double yr = Math.toRadians(yaw);
        double pr = Math.toRadians(pitch);
        double cp = Math.cos(pr);
        return new double[]{-Math.sin(yr) * cp * POWER, -Math.sin(pr) * POWER, Math.cos(yr) * cp * POWER};
    }

    /** One tick: updates {@code vel} in place and returns how far the pearl moves this tick. */
    public static double[] step(double[] vel, boolean modern) {
        if (modern) {
            vel[1] -= GRAVITY;
            scale(vel);
            return vel.clone();
        }
        double[] move = vel.clone();
        scale(vel);
        vel[1] -= GRAVITY;
        return move;
    }

    /** {horizontal distance, height} of a throw at {@code pitch} after {@code ticks} ticks, from where it left. */
    public static double[] after(float pitch, int ticks, boolean modern) {
        double[] vel = launch(0f, pitch);
        double horizontal = 0;
        double y = 0;
        for (int i = 0; i < ticks; i++) {
            double[] move = step(vel, modern);
            horizontal += Math.hypot(move[0], move[2]);
            y += move[1];
        }
        return new double[]{horizontal, y};
    }

    /**
     * The pitch whose throw ends a tick exactly {@code distance} away horizontally, at the height closest to
     * {@code dy} and no more than {@code tolerance} from it; NaN if there is none. The horizontal speed only decays,
     * so each tick count has one pitch up and one down that reach the distance.
     */
    public static float landingPitch(double distance, double dy, double tolerance, boolean modern) {
        float best = Float.NaN;
        double bestError = tolerance;
        double decay = 0;
        for (int ticks = 1; ticks <= MAX_LANDING_TICKS; ticks++) {
            decay += Math.pow(DRAG, modern ? ticks : ticks - 1);
            double cos = distance / (POWER * decay);
            if (cos > 1.0) continue;
            float down = (float) Math.toDegrees(Math.acos(cos));
            for (float pitch : new float[]{down, -down}) {
                double error = Math.abs(after(pitch, ticks, modern)[1] - dy);
                if (error <= bestError) {
                    bestError = error;
                    best = pitch;
                }
            }
        }
        return best;
    }

    private static void scale(double[] vel) {
        vel[0] *= DRAG;
        vel[1] *= DRAG;
        vel[2] *= DRAG;
    }
}
