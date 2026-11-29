package vanita.client.impl.util.player;

/** Looking from one point at another, in Minecraft's angles. Pure: no Minecraft. */
public final class RotationMath {

    private RotationMath() {}

    /** {yaw, pitch}: yaw 0 looks at +Z and 90 at -X, pitch 90 looks straight down. */
    public static float[] rotation(double fromX, double fromY, double fromZ, double toX, double toY, double toZ) {
        double dx = toX - fromX;
        double dy = toY - fromY;
        double dz = toZ - fromZ;
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        return new float[]{wrap(yaw), pitch};
    }

    /** The smallest turn a mouse makes at that sensitivity (0 to 1, the options' 0-200%): vanilla's mouse step times 0.15. */
    public static double mouseStep(double sensitivity) {
        double f = sensitivity * 0.6 + 0.2;
        return f * f * f * 1.2;
    }

    /**
     * {@code to} moved onto the mouse's grid from {@code from}: the turn becomes a whole number of mouse steps, as a
     * real mouse would make it. Grim's aim checks flag turns that are not (Hachimi's MouseSensFix). The turn is the
     * short way round.
     */
    public static float gcdSnap(float from, float to, double sensitivity) {
        double step = mouseStep(sensitivity);
        double turn = wrap(to - from);
        return (float) (from + Math.round(turn / step) * step);
    }

    /** Degrees into [-180, 180). */
    public static float wrap(float degrees) {
        float wrapped = degrees % 360f;
        if (wrapped >= 180f) wrapped -= 360f;
        if (wrapped < -180f) wrapped += 360f;
        return wrapped;
    }
}
