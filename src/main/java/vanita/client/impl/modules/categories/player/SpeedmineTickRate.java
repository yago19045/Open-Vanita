package vanita.client.impl.modules.categories.player;

import java.util.ArrayDeque;

/**
 * The server's tick rate from its time packets (one every 20 ticks), averaged over the last 21; an average above 19.95
 * counts as 20. Starts at 20 until two packets have come.
 */
final class SpeedmineTickRate {
    private static final float MAX = 20f;
    private static final int SAMPLES = 20;

    private final ArrayDeque<Float> samples = new ArrayDeque<>(SAMPLES);
    private long last;
    private float average = MAX;

    synchronized void onTimePacket(long now) {
        if (last != 0L) {
            if (samples.size() > SAMPLES) samples.poll();
            float rate = MAX * (1000f / (float) (now - last));
            samples.add(Math.max(0f, Math.min(MAX, rate)));
            float sum = 0f;
            for (float sample : samples) sum += Math.max(0f, Math.min(MAX, sample));
            if (!samples.isEmpty()) sum /= samples.size();
            average = sum > 19.95 ? MAX : sum;
        }
        last = now;
    }

    /** The average over 20: 1 at full speed. */
    synchronized float scale() {
        return average / MAX;
    }

    synchronized void reset() {
        samples.clear();
        last = 0L;
        average = MAX;
    }
}
