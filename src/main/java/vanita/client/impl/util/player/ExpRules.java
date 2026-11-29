package vanita.client.impl.util.player;

/** AutoExp's pure rules. */
public final class ExpRules {
    /** The pitch the server must have for the bottle to land at your feet. */
    private static final float DOWN_PITCH = 80f;
    private static final float STRAIGHT_DOWN = 90f;

    private ExpRules() {}

    /** Grim only accepts the rotation it already has, so the movement packet must have looked down first. */
    public static boolean aimReady(boolean grim, boolean aimed, float sentPitch) {
        return !grim || (aimed && sentPitch >= DOWN_PITCH);
    }

    /** The pitch on the use packet: the one already sent with Grim, otherwise straight down whatever the aim was. */
    public static float throwPitch(boolean grim, float sentPitch) {
        return grim ? sentPitch : STRAIGHT_DOWN;
    }

    /**
     * Stop: every worn Mending piece's durability share is at or over {@code threshold01}. No such piece counts as
     * repaired (experience cannot repair anything else).
     */
    public static boolean repaired(float[] shares, float threshold01) {
        for (float share : shares) {
            if (share < threshold01) return false;
        }
        return true;
    }
}
