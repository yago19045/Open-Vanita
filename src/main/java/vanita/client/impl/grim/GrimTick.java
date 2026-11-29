package vanita.client.impl.grim;

import vanita.client.impl.util.log.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * The one point where GrimV3 modules work (spec 4.2, Hachimi's TickEntitiesPre): LocalPlayer.tick HEAD, before aiStep
 * and the movement packet. Each listener works out its step, asks GrimRotation for the rotation and acts there, in
 * the order of Hachimi's priorities (GrimRotation's constants), highest first; a tie keeps the registration order.
 * MixinLocalPlayer runs it only in GrimV3. Client thread only; register and unregister may come from anywhere.
 */
public final class GrimTick {
    private record Entry(int priority, Runnable action) {}

    private static volatile List<Entry> entries = List.of();

    private GrimTick() {}

    public static synchronized void register(int priority, Runnable action) {
        List<Entry> next = new ArrayList<>(entries);
        next.add(new Entry(priority, action));
        // List.sort is stable: a tie keeps the registration order.
        next.sort((x, y) -> Integer.compare(y.priority(), x.priority()));
        entries = List.copyOf(next);
    }

    public static synchronized void unregister(Runnable action) {
        List<Entry> next = new ArrayList<>(entries);
        next.removeIf(entry -> entry.action() == action);
        entries = List.copyOf(next);
    }

    /** MixinLocalPlayer, LocalPlayer.tick HEAD in GrimV3. One listener failing does not stop the others. */
    public static void run() {
        for (Entry entry : entries) {
            try {
                entry.action().run();
            } catch (Throwable t) {
                Log.error("A GrimTick listener failed", t);
            }
        }
    }

    /** Tests: no listener. */
    static synchronized void clear() {
        entries = List.of();
    }
}
