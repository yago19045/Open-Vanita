package vanita.client.impl.util.combat;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * Per crystal ID, when it was last hit and how often: a new hit waits the window, and after MAX_HITS the ID is given up
 * until it is gone. Client thread.
 */
public final class Inhibit {
    public static final int MAX_HITS = 3;

    private record Entry(long lastMs, int count) {}

    private final Map<Integer, Entry> entries = new HashMap<>();

    public boolean allows(int id, long nowMs, long windowMs) {
        Entry entry = entries.get(id);
        return entry == null || (entry.count() < MAX_HITS && nowMs - entry.lastMs() >= windowMs);
    }

    /** Hit within the window: the crystal is likely on its way out. */
    public boolean recentlyHit(int id, long nowMs, long windowMs) {
        Entry entry = entries.get(id);
        return entry != null && nowMs - entry.lastMs() < windowMs;
    }

    public void hit(int id, long nowMs) {
        Entry entry = entries.get(id);
        entries.put(id, new Entry(nowMs, entry == null ? 1 : entry.count() + 1));
    }

    /** Drops the IDs that are gone, but only once their last hit is past the window: a predicted one may still spawn. */
    public void retain(IntPredicate alive, long nowMs, long windowMs) {
        entries.entrySet().removeIf(e -> !alive.test(e.getKey()) && nowMs - e.getValue().lastMs() >= windowMs);
    }

    public void clear() {
        entries.clear();
    }
}
