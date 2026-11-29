package vanita.client.impl.util.player;

/** The small numbers behind Velocity. Pure: no Minecraft. */
public final class VelocityMath {
    /** How far the Rotation resync moves the pitch: enough to be a new rotation, too little to see. */
    public static final float PITCH_NUDGE = 0.001f;

    private VelocityMath() {}

    /** 0% horizontal and 0% vertical drop the knockback instead of scaling it to nothing. */
    public static boolean cancels(double horizontalPct, double verticalPct) {
        return horizontalPct <= 0 && verticalPct <= 0;
    }

    /** A percentage as a multiplier, clamped to [0, 1]. */
    public static double factor(double pct) {
        return Math.clamp(pct, 0.0, 100.0) / 100.0;
    }

    /** The pitch moved by PITCH_NUDGE towards 0, so it always differs and never leaves [-90, 90]. */
    public static float nudgePitch(float pitch) {
        return pitch > 0f ? pitch - PITCH_NUDGE : pitch + PITCH_NUDGE;
    }
}
