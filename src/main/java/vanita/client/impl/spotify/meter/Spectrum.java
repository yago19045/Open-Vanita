package vanita.client.impl.spotify.meter;

/**
 * Turns 1024 samples into what the meter draws: log-spaced bands from 20 Hz to 16 kHz as 0..1 levels on a dB
 * scale, the RMS level, the bass level (20–150 Hz) and a short waveform. One instance per stream: it keeps the
 * smoothing between calls.
 */
public final class Spectrum {

    public static final int SIZE = 1024;
    public static final float RATE = 44100f;
    public static final int WAVE_POINTS = 128;
    static final double LOW_HZ = 20;
    static final double HIGH_HZ = 16000;
    static final double BASS_HZ = 150;
    /** The quietest level that still shows; 0 dB (a full-scale sine) is the top. */
    static final double FLOOR_DB = -70;

    public record Frame(float[] bands, float[] wave, float rms, float bass) {
        public static final Frame EMPTY = new Frame(new float[0], new float[0], 0f, 0f);
    }

    private final double[] window = new double[SIZE];
    private final double[] re = new double[SIZE];
    private final double[] im = new double[SIZE];
    private float[] smoothed = new float[0];
    private float bass;

    public Spectrum() {
        for (int i = 0; i < SIZE; i++) window[i] = 0.5 * (1 - Math.cos(2 * Math.PI * i / (SIZE - 1)));
    }

    /** Lower edge of band {@code i} of {@code count}, in Hz; edge {@code count} is the top. */
    public static double edge(int i, int count) {
        return LOW_HZ * Math.pow(HIGH_HZ / LOW_HZ, i / (double) count);
    }

    public static int bandOf(double hz, int count) {
        for (int i = 0; i < count; i++) if (hz < edge(i + 1, count)) return i;
        return count - 1;
    }

    public Frame analyze(float[] samples, int count, float sensitivity, float smoothing) {
        double sumSquares = 0;
        for (int i = 0; i < SIZE; i++) {
            re[i] = samples[i] * window[i];
            im[i] = 0;
            sumSquares += samples[i] * samples[i];
        }
        Fft.transform(re, im);

        if (smoothed.length != count) smoothed = new float[count];
        double binHz = RATE / SIZE;
        int half = SIZE / 2;
        float[] bands = new float[count];
        for (int b = 0; b < count; b++) {
            double lo = edge(b, count);
            double hi = edge(b + 1, count);
            int first = Math.max(1, (int) Math.ceil(lo / binHz));
            int last = Math.min(half, (int) Math.floor(hi / binHz));
            double peak = 0;
            if (first > last) {
                // A band narrower than one bin: the bin nearest its middle.
                peak = amplitude((int) Math.min(half, Math.max(1, Math.round(Math.sqrt(lo * hi) / binHz))));
            } else {
                for (int k = first; k <= last; k++) peak = Math.max(peak, amplitude(k));
            }
            smoothed[b] = smoothed[b] * smoothing + level(peak, sensitivity) * (1 - smoothing);
            bands[b] = smoothed[b];
        }

        double bassPeak = 0;
        for (int k = 1; k * binHz <= BASS_HZ; k++) bassPeak = Math.max(bassPeak, amplitude(k));
        bass = bass * smoothing + level(bassPeak, sensitivity) * (1 - smoothing);

        float rms = (float) Math.min(1, Math.sqrt(sumSquares / SIZE) * sensitivity);
        float[] wave = new float[WAVE_POINTS];
        for (int i = 0; i < WAVE_POINTS; i++) wave[i] = samples[i * SIZE / WAVE_POINTS];
        return new Frame(bands, wave, rms, bass);
    }

    /** Bin {@code k} as the amplitude of a sine: the Hann window halves it, the one-sided spectrum halves it again. */
    private double amplitude(int k) {
        return 4 * Math.hypot(re[k], im[k]) / SIZE;
    }

    private static float level(double amplitude, float sensitivity) {
        if (amplitude <= 0) return 0f;
        double db = 20 * Math.log10(amplitude);
        double level = (db - FLOOR_DB) / -FLOOR_DB * sensitivity;
        return (float) Math.max(0, Math.min(1, level));
    }
}
