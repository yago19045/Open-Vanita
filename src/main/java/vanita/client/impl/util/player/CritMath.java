package vanita.client.impl.util.player;

/** The fake hops Criticals sends before a hit. Pure: no Minecraft. */
public final class CritMath {
    /** Packet: just off the ground and back. */
    public static final double[] PACKET = {0.0625101, 0.0};
    /** NCP: two steps up at the peak of a small hop. */
    public static final double[] NCP = {0.11, 0.1100013579};
    /** NCP in a cobweb, where the hop is slower. */
    public static final double[] NCP_WEB = {0.0625101, 0.0, 0.0125, 0.0};
    /** Grim: a hair below the feet, off the ground. */
    public static final double GRIM = -1.0E-6;
    /** 2b2t: two heights, each with its own pitch. */
    public static final double[] STRICT = {0.0626, 0.0455};
    /** 2b2t: how far apart the two pitches are, so neither packet repeats the rotation. */
    public static final float PITCH_STEP = 0.0086f;

    private CritMath() {}

    /**
     * True when the last offset sent leaves the player above the feet. The server keeps that height until a movement
     * packet with a position follows, and vanilla sends none while the player stands still, since its xLast/yLast never
     * saw the hop. The GrimDuplicate silent rotation would also repeat it.
     */
    public static boolean needsLanding(double[] offsets) {
        return offsets.length > 0 && offsets[offsets.length - 1] != 0.0;
    }

    /** The two pitches for 2b2t: one step above and one below, both kept inside [-90, 90]. */
    public static float[] strictPitches(float pitch) {
        float clamped = Math.clamp(pitch, -90f + PITCH_STEP, 90f - PITCH_STEP);
        return new float[]{clamped + PITCH_STEP, clamped - PITCH_STEP};
    }
}
