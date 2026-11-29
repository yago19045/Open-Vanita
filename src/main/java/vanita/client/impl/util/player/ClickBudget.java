package vanita.client.impl.util.player;

import java.util.ArrayDeque;

/**
 * The server's CLICK_WINDOW limit: it kicks past 82 container clicks and offhand swaps in 4000 ms ("Too many packets.
 * Limit: packets.CLICK_WINDOW (82 / 4000 ms)"). Every one that really goes out is counted here (PacketOrder.sent), and
 * the senders ask for room first. Ordinary actions and offhand placements stop at {@link #CAP}; totem moves
 * (AutoTotem, MainHand) go on up to {@link #TOTEM_CAP}, so a burst of placements never keeps a totem out. Both stay
 * under 82 to absorb the jitter that bunches packets on the way.
 */
public final class ClickBudget {
    public static final long WINDOW_MS = 4000;
    /** Ordinary clicks and offhand placements. */
    public static final int CAP = 66;
    /** Totem moves, above everything else. */
    public static final int TOTEM_CAP = 78;

    private static final ClickBudget GLOBAL = new ClickBudget(WINDOW_MS);

    private final long windowNanos;
    private final ArrayDeque<Long> sent = new ArrayDeque<>();

    ClickBudget(long windowMs) {
        this.windowNanos = windowMs * 1_000_000L;
    }

    /** {@code count} more fit under {@code cap} in the window ending {@code nowMs}. */
    boolean room(long nowMs, int count, int cap) {
        return roomNanos(nowMs * 1_000_000L, count, cap);
    }

    void record(long nowMs) {
        recordNanos(nowMs * 1_000_000L);
    }

    int count(long nowMs) {
        synchronized (this) {
            prune(nowMs * 1_000_000L);
            return sent.size();
        }
    }

    private synchronized boolean roomNanos(long now, int count, int cap) {
        prune(now);
        return sent.size() + count <= cap;
    }

    private synchronized void recordNanos(long now) {
        prune(now);
        sent.addLast(now);
    }

    private void prune(long now) {
        while (!sent.isEmpty() && now - sent.peekFirst() >= windowNanos) sent.pollFirst();
    }

    /** A totem move (one click or one swap) fits. */
    public static boolean roomForTotem() {
        return GLOBAL.roomNanos(System.nanoTime(), 1, TOTEM_CAP);
    }

    /** An offhand placement (two swaps) fits. */
    public static boolean roomForOffhandPlace() {
        return GLOBAL.roomNanos(System.nanoTime(), 2, CAP);
    }

    /** {@code count} clicks of an ordinary inventory action fit. */
    public static boolean roomFor(int count) {
        return GLOBAL.roomNanos(System.nanoTime(), count, CAP);
    }

    /** PacketOrder.sent: a container click or an offhand swap went out. */
    static void sent() {
        GLOBAL.recordNanos(System.nanoTime());
    }
}
