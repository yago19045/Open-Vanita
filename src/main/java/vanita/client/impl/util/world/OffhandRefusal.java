package vanita.client.impl.util.world;

/**
 * Backs off OffhandPlace while the server refuses it. A refused offhand crystal comes back as a full inventory resync
 * right after the swap sequence (and the client briefly shows the crystal in the offhand); on some servers every
 * place after the first in a burst is refused, while the first one after a second of rest goes through. So a resync
 * within {@link #WINDOW_MS} of a sequence pauses the offhand route for {@link #PAUSE_MS}, and crystals go through the
 * hotbar meanwhile. Times are wall-clock milliseconds; the resync arrives on the network thread.
 */
public final class OffhandRefusal {
    static final long WINDOW_MS = 400L;
    static final long PAUSE_MS = 1000L;

    private static volatile long lastSequenceMs = Long.MIN_VALUE / 2;
    private static volatile long pausedUntilMs = Long.MIN_VALUE / 2;

    private OffhandRefusal() {}

    /** An offhand crystal swap sequence went out. */
    public static void sent(long now) {
        lastSequenceMs = now;
    }

    /** The server resent the whole player inventory. */
    public static void resync(long now) {
        if (now - lastSequenceMs <= WINDOW_MS) pausedUntilMs = now + PAUSE_MS;
    }

    /** OffhandPlace may be used now. */
    public static boolean allowed(long now) {
        return now >= pausedUntilMs;
    }

    static void reset() {
        lastSequenceMs = Long.MIN_VALUE / 2;
        pausedUntilMs = Long.MIN_VALUE / 2;
    }
}
