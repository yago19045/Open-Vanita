package vanita.client.impl.util.render.chams;

import java.util.ArrayDeque;
import java.util.Iterator;

/** Items that live for a duration, oldest first, at most LIMIT of them. Pure: no Minecraft. Not thread-safe. */
public final class PopTimeline<T> {
    public static final int LIMIT = 10;

    /** Must not add, remove or clear items; remove them after the pass with {@link #remove}. */
    public interface Visitor<T> {
        /** @param progress 0 when added, towards 1 at the end; {@code alpha = 1 - progress} */
        void visit(T item, float progress, float alpha);
    }

    private record Entry<T>(T item, long startMs) {
    }

    private final ArrayDeque<Entry<T>> entries = new ArrayDeque<>();

    /** At the limit, the oldest item leaves to make room. */
    public void add(T item, long nowMs) {
        if (entries.size() >= LIMIT) entries.pollFirst();
        entries.addLast(new Entry<>(item, nowMs));
    }

    /** Visits the live items, oldest first, and drops the ones whose time is up. A clock going back reads as the start. */
    public void forEachAlive(long nowMs, double durationS, Visitor<T> visitor) {
        Iterator<Entry<T>> it = entries.iterator();
        while (it.hasNext()) {
            Entry<T> entry = it.next();
            double progress = !(durationS > 0) ? 1.0 : (nowMs - entry.startMs()) / (durationS * 1000.0);
            if (progress >= 1.0) {
                it.remove();
                continue;
            }
            float p = (float) Math.max(0.0, progress);
            visitor.visit(entry.item(), p, 1f - p);
        }
    }

    public int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public void clear() {
        entries.clear();
    }

    /** Drops every entry holding this item (identity). Call it after a pass, never from the visitor. */
    public void remove(T item) {
        entries.removeIf(entry -> entry.item() == item);
    }
}
