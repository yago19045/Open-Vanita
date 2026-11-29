package vanita.client.impl.spotify.meter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpectrumTest {

    private static float[] sine(double hz, double amplitude) {
        float[] out = new float[Spectrum.SIZE];
        for (int i = 0; i < out.length; i++) out[i] = (float) (amplitude * Math.sin(2 * Math.PI * hz * i / Spectrum.RATE));
        return out;
    }

    private static int loudest(float[] bands) {
        int best = 0;
        for (int i = 1; i < bands.length; i++) if (bands[i] > bands[best]) best = i;
        return best;
    }

    @Test
    void fftOfAnImpulseIsFlat() {
        double[] re = new double[16];
        double[] im = new double[16];
        re[0] = 1;
        Fft.transform(re, im);
        for (int k = 0; k < 16; k++) assertEquals(1.0, Math.hypot(re[k], im[k]), 1e-9);
    }

    @Test
    void fftFindsTheSineBin() {
        int n = 64;
        double[] re = new double[n];
        double[] im = new double[n];
        for (int i = 0; i < n; i++) re[i] = Math.sin(2 * Math.PI * 8 * i / n);
        Fft.transform(re, im);
        assertEquals(n / 2.0, Math.hypot(re[8], im[8]), 1e-6);
        assertEquals(0.0, Math.hypot(re[3], im[3]), 1e-6);
    }

    @Test
    void aOneKilohertzSineLandsInItsBand() {
        Spectrum.Frame frame = new Spectrum().analyze(sine(1000, 0.5), 32, 1f, 0f);
        assertEquals(Spectrum.bandOf(1000, 32), loudest(frame.bands()));
        assertTrue(frame.bands()[loudest(frame.bands())] > 0.8f);
        assertTrue(frame.rms() > 0.3f);
    }

    @Test
    void bassTracksLowNotes() {
        Spectrum spectrum = new Spectrum();
        assertTrue(spectrum.analyze(sine(80, 0.5), 32, 1f, 0f).bass() > 0.8f);
        assertTrue(new Spectrum().analyze(sine(5000, 0.5), 32, 1f, 0f).bass() < 0.5f);
    }

    @Test
    void silenceGivesZeros() {
        Spectrum.Frame frame = new Spectrum().analyze(new float[Spectrum.SIZE], 48, 2f, 0f);
        assertEquals(48, frame.bands().length);
        for (float band : frame.bands()) assertEquals(0f, band);
        assertEquals(0f, frame.rms());
        assertEquals(0f, frame.bass());
        assertEquals(Spectrum.WAVE_POINTS, frame.wave().length);
    }

    @Test
    void smoothingConverges() {
        float[] signal = sine(1000, 0.5);
        float target = new Spectrum().analyze(signal, 32, 1f, 0f).bands()[Spectrum.bandOf(1000, 32)];
        Spectrum smooth = new Spectrum();
        float first = smooth.analyze(signal, 32, 1f, 0.9f).bands()[Spectrum.bandOf(1000, 32)];
        assertTrue(first < target * 0.2f);
        float last = first;
        for (int i = 0; i < 200; i++) last = smooth.analyze(signal, 32, 1f, 0.9f).bands()[Spectrum.bandOf(1000, 32)];
        assertEquals(target, last, 0.01f);
    }

    @Test
    void bandEdgesSpanTheAudibleRange() {
        assertEquals(20.0, Spectrum.edge(0, 64), 1e-9);
        assertEquals(16000.0, Spectrum.edge(64, 64), 1e-6);
        assertEquals(0, Spectrum.bandOf(20.5, 64));
        assertEquals(1, Spectrum.bandOf(23, 64));
        assertEquals(63, Spectrum.bandOf(15999, 64));
    }
}
