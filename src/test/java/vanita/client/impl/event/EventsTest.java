package vanita.client.impl.event;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventsTest {

    static final class Ping implements Event {
    }

    static final class Stoppable extends CancellableEvent {
    }

    static class Parent implements Event {
    }

    static final class Child extends Parent {
    }

    private final List<Events.Handler<?>> registered = new ArrayList<>();
    private final List<String> calls = new ArrayList<>();

    private <T extends Event> void on(Class<T> type, Priority priority, boolean receiveCancelled, Consumer<T> action) {
        registered.add(Events.on(type, priority, receiveCancelled, action));
    }

    @AfterEach
    void cleanup() {
        registered.forEach(Events::off);
        registered.clear();
    }

    @Test
    void higherPriorityRunsFirstAndSamePriorityKeepsRegistrationOrder() {
        on(Ping.class, Priority.LOW, false, e -> calls.add("low"));
        on(Ping.class, Priority.NORMAL, false, e -> calls.add("normal-1"));
        on(Ping.class, Priority.HIGHEST, false, e -> calls.add("highest"));
        on(Ping.class, Priority.NORMAL, false, e -> calls.add("normal-2"));

        Events.post(new Ping());

        assertEquals(List.of("highest", "normal-1", "normal-2", "low"), calls);
    }

    @Test
    void cancelledEventSkipsHandlersThatDoNotReceiveCancelled() {
        on(Stoppable.class, Priority.HIGH, false, e -> {
            calls.add("canceller");
            e.cancel();
        });
        on(Stoppable.class, Priority.NORMAL, false, e -> calls.add("skipped"));
        on(Stoppable.class, Priority.LOW, true, e -> calls.add("observer"));

        Stoppable event = Events.post(new Stoppable());

        assertTrue(event.isCancelled());
        assertEquals(List.of("canceller", "observer"), calls);
    }

    @Test
    void offRemovesHandler() {
        Events.Handler<Ping> handler = Events.on(Ping.class, e -> calls.add("ping"));
        Events.off(handler);

        Events.post(new Ping());

        assertTrue(calls.isEmpty());
    }

    @Test
    void throwingHandlerDoesNotStopOthers() {
        on(Ping.class, Priority.HIGH, false, e -> {
            throw new IllegalStateException("boom");
        });
        on(Ping.class, Priority.NORMAL, false, e -> calls.add("after"));

        Events.post(new Ping());

        assertEquals(List.of("after"), calls);
    }

    @Test
    void dispatchUsesExactEventClass() {
        on(Parent.class, Priority.NORMAL, false, e -> calls.add("parent"));

        Events.post(new Child());

        assertTrue(calls.isEmpty());
    }
}
