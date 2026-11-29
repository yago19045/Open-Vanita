package vanita.client.impl.irc;

/** When a connection is given up for silent: a ping every 30 s, and no pong for 60 s means it is dead. */
final class Keepalive {
    static final long PING_MS = 30_000;
    static final long TIMEOUT_MS = 60_000;

    private volatile long lastPong;

    /** {@code nowMs} is when the connection opened: it counts as the first pong. */
    Keepalive(long nowMs) {
        lastPong = nowMs;
    }

    void pong(long nowMs) {
        lastPong = nowMs;
    }

    boolean expired(long nowMs) {
        return nowMs - lastPong >= TIMEOUT_MS;
    }
}
