package vanita.client.impl.irc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeepaliveTest {
    @Test
    void aliveUntil60sWithoutAPong() {
        Keepalive alive = new Keepalive(1_000);
        assertFalse(alive.expired(1_000 + Keepalive.PING_MS));
        assertFalse(alive.expired(1_000 + Keepalive.TIMEOUT_MS - 1));
        assertTrue(alive.expired(1_000 + Keepalive.TIMEOUT_MS));
    }

    @Test
    void aPongPushesTheDeadlineBack() {
        Keepalive alive = new Keepalive(0);
        alive.pong(30_000);
        assertFalse(alive.expired(60_000));
        assertTrue(alive.expired(90_000));
    }

    @Test
    void twoMissedPingsAreTheTimeout() {
        // pings at 30 s and 60 s: the second beat finds no pong since the open
        assertTrue(2 * Keepalive.PING_MS >= Keepalive.TIMEOUT_MS);
    }
}
