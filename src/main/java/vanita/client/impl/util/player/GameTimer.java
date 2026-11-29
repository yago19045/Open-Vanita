package vanita.client.impl.util.player;

/**
 * The client's tick speed: 1 is normal, 1.08 runs ticks 8% faster. Read by MixinDeltaTrackerTimer every frame;
 * whoever sets it resets it when done.
 */
public final class GameTimer {
    private static volatile float multiplier = 1.0f;

    private GameTimer() {}

    public static float get() {
        return multiplier;
    }

    /** Values at or below 0 would stop the game; they reset instead. */
    public static void set(float value) {
        multiplier = value > 0f ? value : 1.0f;
    }

    public static void reset() {
        multiplier = 1.0f;
    }
}
