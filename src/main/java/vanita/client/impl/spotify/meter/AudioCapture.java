package vanita.client.impl.spotify.meter;

import vanita.client.impl.util.log.Log;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Listens to what the PC plays on a daemon thread and keeps the latest {@link Spectrum.Frame}. Auto reads the default
 * output back through WASAPI loopback (any headset, no setup), falling back to "Stereo Mix"; a named input is a
 * recording device. It runs only while something asks for frames, and stops two seconds after.
 */
public final class AudioCapture {

    public enum State { IDLE, RUNNING, UNAVAILABLE }

    /** Mono samples from somewhere. Capture thread. */
    interface Source {
        /** Fills the start of {@code out}; 0 when nothing came yet, -1 when the source is gone. */
        int read(float[] out) throws InterruptedException;

        void close();
    }

    public static final String AUTO = "Auto";
    private static final long IDLE_CLOSE_MS = 2000;
    private static final long RETRY_MS = 5000;
    private static final long LIST_MS = 5000;
    private static final int HOP = 512;
    private static final AudioFormat MONO = new AudioFormat(Spectrum.RATE, 16, 1, true, false);
    private static final AudioFormat STEREO = new AudioFormat(Spectrum.RATE, 16, 2, true, false);
    private static final String[] LOOPBACK_NAMES = {"stereo mix", "mixagem est", "what u hear", "loopback"};

    private static AudioCapture instance;
    private static List<String> inputs = List.of(AUTO);
    private static long listedAt = -LIST_MS;

    public static AudioCapture get() {
        if (instance == null) instance = new AudioCapture();
        return instance;
    }

    private volatile Spectrum.Frame frame = Spectrum.Frame.EMPTY;
    private volatile State state = State.IDLE;
    private volatile long demandAt;
    private volatile long failedAt = -RETRY_MS;
    private volatile String input = AUTO;
    private volatile int bands = 64;
    private volatile float sensitivity = 1f;
    private volatile float smoothing = 0.6f;
    private Thread worker;

    private AudioCapture() {
    }

    /** Choices for the "Input" setting: Auto, then every device that can record. */
    public static synchronized List<String> inputs() {
        long now = System.currentTimeMillis();
        if (now - listedAt < LIST_MS) return inputs;
        listedAt = now;
        List<String> out = new ArrayList<>();
        out.add(AUTO);
        for (Mixer.Info info : AudioSystem.getMixerInfo()) {
            try {
                Mixer mixer = AudioSystem.getMixer(info);
                boolean records = mixer.isLineSupported(new DataLine.Info(TargetDataLine.class, STEREO))
                        || mixer.isLineSupported(new DataLine.Info(TargetDataLine.class, MONO));
                if (records && !out.contains(info.getName())) out.add(info.getName());
            } catch (RuntimeException ignored) {
                // A device that cannot be asked is not offered.
            }
        }
        if (!out.equals(inputs)) Log.info("Audio inputs: {}", out);
        inputs = List.copyOf(out);
        return inputs;
    }

    /** The loopback device among {@code names}: "Stereo Mix" or a translation of it; empty when there is none. */
    public static String loopback(List<String> names) {
        for (String name : names) {
            String lower = name.toLowerCase(Locale.ROOT);
            for (String hint : LOOPBACK_NAMES) if (lower.contains(hint)) return name;
        }
        return "";
    }

    public State state() {
        return state;
    }

    /** The latest analysis; asking keeps the capture running for two more seconds. Render thread. */
    public Spectrum.Frame frame(String input, int bands, float sensitivity, float smoothing) {
        long now = System.currentTimeMillis();
        demandAt = now;
        this.bands = bands;
        this.sensitivity = sensitivity;
        this.smoothing = smoothing;
        if (!input.equals(this.input)) {
            this.input = input;
            failedAt = -RETRY_MS;
        }
        if (worker == null || !worker.isAlive()) {
            if (state == State.UNAVAILABLE && now - failedAt < RETRY_MS) return frame;
            worker = new Thread(this::run, "Vanita audio capture");
            worker.setDaemon(true);
            worker.start();
        }
        return frame;
    }

    private void run() {
        String wanted = input;
        Source source = openSource(wanted);
        if (source == null) {
            frame = Spectrum.Frame.EMPTY;
            failedAt = System.currentTimeMillis();
            state = State.UNAVAILABLE;
            return;
        }
        state = State.RUNNING;
        Spectrum spectrum = new Spectrum();
        float[] samples = new float[8192];
        float[] window = new float[Spectrum.SIZE];
        try {
            while (System.currentTimeMillis() - demandAt < IDLE_CLOSE_MS && wanted.equals(input)) {
                int n = source.read(samples);
                if (n < 0) break;
                if (n == 0) continue;
                int take = Math.min(n, Spectrum.SIZE);
                System.arraycopy(window, take, window, 0, Spectrum.SIZE - take);
                System.arraycopy(samples, n - take, window, Spectrum.SIZE - take, take);
                frame = spectrum.analyze(window, bands, sensitivity, smoothing);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            source.close();
            frame = Spectrum.Frame.EMPTY;
            state = State.IDLE;
        }
    }

    private static Source openSource(String wanted) {
        if (AUTO.equals(wanted)) {
            Source loopback = WasapiLoopback.open();
            if (loopback != null) return loopback;
        }
        String name = AUTO.equals(wanted) ? loopback(inputs()) : wanted;
        if (name.isEmpty()) {
            Log.warn("Audio capture: no loopback and no Stereo Mix among {}", inputs());
            return null;
        }
        TargetDataLine line = open(name);
        Log.info("Audio capture: {} -> {}", name, line == null ? "failed" : line.getFormat());
        return line == null ? null : new LineSource(line);
    }

    /** A Java Sound recording line, 16-bit little-endian. */
    private record LineSource(TargetDataLine line) implements Source {
        @Override
        public int read(float[] out) {
            int channels = line.getFormat().getChannels();
            byte[] buffer = new byte[Math.min(out.length, HOP) * 2 * channels];
            int samples = line.read(buffer, 0, buffer.length) / (2 * channels);
            for (int i = 0; i < samples; i++) {
                float sum = 0;
                for (int c = 0; c < channels; c++) {
                    int at = (i * channels + c) * 2;
                    sum += (short) ((buffer[at] & 0xFF) | (buffer[at + 1] << 8)) / 32768f;
                }
                out[i] = sum / channels;
            }
            return Math.max(0, samples);
        }

        @Override
        public void close() {
            line.stop();
            line.close();
        }
    }

    private static TargetDataLine open(String name) {
        for (Mixer.Info info : AudioSystem.getMixerInfo()) {
            if (!info.getName().equals(name)) continue;
            Mixer mixer = AudioSystem.getMixer(info);
            for (AudioFormat format : new AudioFormat[]{STEREO, MONO}) {
                DataLine.Info lineInfo = new DataLine.Info(TargetDataLine.class, format);
                if (!mixer.isLineSupported(lineInfo)) continue;
                try {
                    TargetDataLine line = (TargetDataLine) mixer.getLine(lineInfo);
                    line.open(format, HOP * 4 * format.getFrameSize());
                    line.start();
                    return line;
                } catch (LineUnavailableException | RuntimeException e) {
                    Log.error("Audio input {} could not be opened: {}", name, e.getClass().getSimpleName());
                }
            }
        }
        return null;
    }
}
