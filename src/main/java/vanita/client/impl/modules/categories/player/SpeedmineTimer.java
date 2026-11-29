package vanita.client.impl.modules.categories.player;

import java.util.function.LongSupplier;

/** Speedmine's stopwatch: time since the last reset; a cleared (or never reset) timer has long elapsed. */
final class SpeedmineTimer {
    private final LongSupplier clock;
    private long last = -1L;

    SpeedmineTimer() {
        this(System::currentTimeMillis);
    }

    SpeedmineTimer(LongSupplier clock) {
        this.clock = clock;
    }

    void reset() {
        last = clock.getAsLong();
    }

    void clear() {
        last = -1L;
    }

    boolean hasElapsed(long ms) {
        return clock.getAsLong() - last >= ms;
    }

    /** {@code seconds} as whole milliseconds. */
    boolean hasElapsedSeconds(double seconds) {
        return hasElapsed((long) (seconds * 1000.0));
    }

    boolean hasElapsedAndReset(long ms) {
        boolean elapsed = hasElapsed(ms);
        if (elapsed) reset();
        return elapsed;
    }
}
