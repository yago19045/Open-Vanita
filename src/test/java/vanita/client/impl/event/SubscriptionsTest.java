package vanita.client.impl.event;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubscriptionsTest {

    static final class Ping implements Event {
    }

    private final Subscriptions subscriptions = new Subscriptions();
    private final List<String> calls = new ArrayList<>();

    @AfterEach
    void cleanup() {
        subscriptions.unsubscribe();
    }

    @Test
    void handlersOnlyReceiveEventsWhileSubscribed() {
        subscriptions.add(Ping.class, Priority.NORMAL, e -> calls.add("ping"));

        Events.post(new Ping());
        subscriptions.subscribe();
        assertTrue(subscriptions.isSubscribed());
        Events.post(new Ping());
        subscriptions.unsubscribe();
        assertFalse(subscriptions.isSubscribed());
        Events.post(new Ping());

        assertEquals(List.of("ping"), calls);
    }

    @Test
    void addWhileSubscribedRegistersImmediately() {
        subscriptions.subscribe();
        subscriptions.add(Ping.class, Priority.NORMAL, e -> calls.add("late"));

        Events.post(new Ping());

        assertEquals(List.of("late"), calls);
    }

    @Test
    void subscribeTwiceDoesNotDuplicateHandlers() {
        subscriptions.add(Ping.class, Priority.NORMAL, e -> calls.add("ping"));
        subscriptions.subscribe();
        subscriptions.subscribe();

        Events.post(new Ping());

        assertEquals(List.of("ping"), calls);
    }

    @Test
    void resubscribeAfterUnsubscribeWorks() {
        subscriptions.add(Ping.class, Priority.NORMAL, e -> calls.add("ping"));
        subscriptions.subscribe();
        subscriptions.unsubscribe();
        subscriptions.subscribe();

        Events.post(new Ping());

        assertEquals(List.of("ping"), calls);
    }

    @Test
    void priorityIsForwardedToTheBus() {
        Events.Handler<Ping> busNormal = Events.on(Ping.class, e -> calls.add("bus-normal"));
        try {
            subscriptions.add(Ping.class, Priority.HIGHEST, e -> calls.add("sub-highest"));
            subscriptions.subscribe();

            Events.post(new Ping());
        } finally {
            Events.off(busNormal);
        }

        assertEquals(List.of("sub-highest", "bus-normal"), calls);
    }

    @Test
    void addRejectsNullArguments() {
        assertThrows(NullPointerException.class, () -> subscriptions.add(null, Priority.NORMAL, e -> {}));
        assertThrows(NullPointerException.class, () -> subscriptions.add(Ping.class, null, e -> {}));
        assertThrows(NullPointerException.class, () -> subscriptions.add(Ping.class, Priority.NORMAL, null));

        subscriptions.subscribe();
        Events.post(new Ping());

        assertEquals(List.of(), calls);
    }
}
