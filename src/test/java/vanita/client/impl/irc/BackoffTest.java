package vanita.client.impl.irc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BackoffTest {
    @Test
    void doublesUpToThirtySecondsAndResets() {
        Backoff backoff = new Backoff();
        long[] expected = {1000, 2000, 4000, 8000, 16000, 30000, 30000};
        for (long delay : expected) assertEquals(delay, backoff.nextDelayMs());
        backoff.reset();
        assertEquals(1000, backoff.nextDelayMs());
    }
}
