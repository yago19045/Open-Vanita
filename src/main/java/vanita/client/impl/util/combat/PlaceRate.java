package vanita.client.impl.util.combat;

import java.util.ArrayDeque;

/**
 * PlaceLimit: some servers take only so many crystals a second. Past that they refuse every click until a second has
 * passed since the first of the burst, and the place stalls for half a second. Here the places go evenly spaced, at
 * most {@code perSecond} in any second plus {@link #WINDOW_MARGIN_MS}, so none is refused and the rhythm stays even.
 * Times are wall-clock milliseconds, on the game thread.
 */
public final class PlaceRate {
    static final long WINDOW_MS = 1000L;
    /** Covers the ping jitter between our clicks and when the server handles them. */
    static final long WINDOW_MARGIN_MS = 50L;
    /** A tick is never exactly 50 ms: a spacing of 250 ms must still go on the fifth tick. */
    static final long SPACING_SLACK_MS = 10L;

    private final ArrayDeque<Long> recent = new ArrayDeque<>();

    /** A place may go now; {@code perSecond} 0 or less turns the limit off. */
    public boolean allows(long now, int perSecond) {
        if (perSecond <= 0) return true;
        while (recent.size() > perSecond) recent.removeFirst();
        if (recent.isEmpty()) return true;
        if (now - recent.peekLast() < WINDOW_MS / perSecond - SPACING_SLACK_MS) return false;
        return recent.size() < perSecond || now - recent.peekFirst() >= WINDOW_MS + WINDOW_MARGIN_MS;
    }

    /** A place went out. */
    public void placed(long now) {
        recent.addLast(now);
        while (recent.size() > 20) recent.removeFirst();
    }

    public void clear() {
        recent.clear();
    }
}
