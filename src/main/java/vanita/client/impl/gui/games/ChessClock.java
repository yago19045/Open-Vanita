package vanita.client.impl.gui.games;

/** Two countdowns, one running at a time: the side to move. Times in milliseconds of the wall clock. */
public final class ChessClock {
    private final long[] left = new long[2];
    /** {@link ChessBoard#WHITE}, {@link ChessBoard#BLACK}, or 0 when stopped. */
    private int running;
    private long since;

    public ChessClock(long totalMs, long now) {
        left[0] = totalMs;
        left[1] = totalMs;
        running = ChessBoard.WHITE;
        since = now;
    }

    private static int index(int side) {
        return side == ChessBoard.WHITE ? 0 : 1;
    }

    public long left(int side, long now) {
        long ms = left[index(side)];
        if (side == running) ms -= now - since;
        return Math.max(0, ms);
    }

    /** Stops the running side, keeping what it has left, and starts {@code side} (0 starts none). */
    public void switchTo(int side, long now) {
        if (running != 0) left[index(running)] = left(running, now);
        running = side;
        since = now;
    }

    /** What the other client said {@code side} has left. */
    public void set(int side, long ms, long now) {
        left[index(side)] = Math.max(0, ms);
        if (side == running) since = now;
    }

    public void stop(long now) {
        switchTo(0, now);
    }
}
