package vanita.client.impl.util.player;

/**
 * When the Grim modes of Velocity may cancel knockback: not right after a server setback, and not while
 * backing off from a setback that followed a cancel. Pure; times in ms. Setbacks arrive on the network
 * thread and the checks run on the client thread, hence the synchronisation.
 */
public final class VelocityGuard {
    /** A setback this soon after a cancel counts as caused by it. */
    public static final long BLAME_WINDOW_MS = 1000;
    private static final long NEVER = Long.MIN_VALUE / 4;

    private long lastSetbackMs = NEVER;
    private long lastCancelMs = NEVER;
    private long pausedUntilMs = NEVER;

    /** @param backoffMs how long to stop cancelling when this setback follows a cancel; 0 turns it off */
    public synchronized void onSetback(long nowMs, long backoffMs) {
        lastSetbackMs = nowMs;
        if (backoffMs > 0 && nowMs - lastCancelMs <= BLAME_WINDOW_MS) pausedUntilMs = nowMs + backoffMs;
    }

    public synchronized void onCancel(long nowMs) {
        lastCancelMs = nowMs;
    }

    public synchronized boolean allows(long nowMs, long setbackDelayMs) {
        return !backingOff(nowMs) && nowMs - lastSetbackMs >= setbackDelayMs;
    }

    public synchronized boolean backingOff(long nowMs) {
        return nowMs < pausedUntilMs;
    }

    public synchronized void reset() {
        lastSetbackMs = NEVER;
        lastCancelMs = NEVER;
        pausedUntilMs = NEVER;
    }
}
