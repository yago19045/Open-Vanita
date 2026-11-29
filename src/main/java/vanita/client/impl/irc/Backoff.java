package vanita.client.impl.irc;

/** Waits between reconnects: 1 s, doubling, at most 30 s; a good connection starts it over. */
public final class Backoff {
    private static final long FIRST_MS = 1000L;
    private static final long MAX_MS = 30_000L;
    private long next = FIRST_MS;

    public synchronized long nextDelayMs() {
        long delay = next;
        next = Math.min(MAX_MS, next * 2);
        return delay;
    }

    public synchronized void reset() {
        next = FIRST_MS;
    }
}
