package vanita.client.impl.event;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Listeners that are registered on the bus together and removed together.
 * Modules keep one so their listeners are active only while enabled.
 */
public final class Subscriptions {

    private record Spec<T extends Event>(Class<T> type, Priority priority, Consumer<T> action) {
        Spec {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(priority, "priority");
            Objects.requireNonNull(action, "action");
        }

        Events.Handler<T> register() {
            return Events.on(type, priority, action);
        }
    }

    private final List<Spec<?>> specs = new ArrayList<>();
    private final List<Events.Handler<?>> handlers = new ArrayList<>();
    private boolean subscribed;

    public synchronized <T extends Event> void add(Class<T> type, Priority priority, Consumer<T> action) {
        Spec<T> spec = new Spec<>(type, priority, action);
        specs.add(spec);
        if (subscribed) handlers.add(spec.register());
    }

    public synchronized void subscribe() {
        if (subscribed) return;
        subscribed = true;
        for (Spec<?> spec : specs) handlers.add(spec.register());
    }

    public synchronized void unsubscribe() {
        if (!subscribed) return;
        subscribed = false;
        handlers.forEach(Events::off);
        handlers.clear();
    }

    public synchronized boolean isSubscribed() {
        return subscribed;
    }
}
