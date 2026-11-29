package vanita.client.impl.util.player;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Mio's 2b2t limiter: at most 280 actions a second in all and 90 hits and digs, so the server never kicks for packet
 * spam. Important packets (the start or abort of a dig, the offhand swap, a pong) may go up to 320 and 100. A swing
 * waits while the hit window is full. Kept pure: the caller sorts the packet and gives the time.
 */
public final class PacketLimiter {

    static final long WINDOW_MS = 1000L;
    static final int GLOBAL = 280, GLOBAL_IMPORTANT = 320;
    static final int INTERACTS = 90, INTERACTS_IMPORTANT = 100;

    private final Deque<Long> global = new ArrayDeque<>();
    private final Deque<Long> interacts = new ArrayDeque<>();

    /**
     * Whether a packet may go now, counting it when it does. {@code inGlobal} and {@code inInteracts} say which
     * windows it counts in; {@code swing} marks a swing, which counts in neither.
     */
    public synchronized boolean admit(long now, boolean inGlobal, boolean inInteracts, boolean swing, boolean important) {
        trim(global, now);
        trim(interacts, now);
        if (swing && interacts.size() >= INTERACTS) return false;
        if (inGlobal && global.size() >= (important ? GLOBAL_IMPORTANT : GLOBAL)) return false;
        if (inInteracts && interacts.size() >= (important ? INTERACTS_IMPORTANT : INTERACTS)) return false;
        if (inGlobal) global.addLast(now);
        if (inInteracts) interacts.addLast(now);
        return true;
    }

    private static void trim(Deque<Long> window, long now) {
        while (!window.isEmpty() && now - window.peekFirst() > WINDOW_MS) window.pollFirst();
    }
}
