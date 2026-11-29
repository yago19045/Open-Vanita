package vanita.client.impl.util.sound;

import vanita.client.impl.util.log.Log;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Plays the client's sounds on a {@code SourceDataLine}, outside the game's sound engine, so any file of the folder
 * plays without a resource pack. With Overlay on one sound plays at a time and a new one cuts the old; off, they sound
 * together. A new sound never waits its turn.
 *
 * <p>A cut goes by generation: the newcomer bumps the counter and stops the open lines, and the old thread sees it is
 * no longer current and leaves on its own, never dying inside a native write.
 */
public final class SoundPlayer {
    /** Never queues: a SynchronousQueue makes the pool start (or reuse) a thread at once. */
    private static final ThreadPoolExecutor POOL = new ThreadPoolExecutor(0, 8, 20L, TimeUnit.SECONDS,
            new SynchronousQueue<>(), runnable -> {
                Thread thread = new Thread(runnable, "Vanita-Sound");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.DiscardPolicy());

    private static final AtomicLong GENERATION = new AtomicLong();
    /** A sound started with Overlay off: nothing cuts it. */
    private static final long UNCUTTABLE = -1L;
    /** The cuttable lines playing now. */
    private static final Set<SourceDataLine> LINES = ConcurrentHashMap.newKeySet();
    /** Frames per write, about 21 ms at 48 kHz: the most a cut lags. */
    private static final int CHUNK_FRAMES = 1024;

    private SoundPlayer() {
    }

    /** {@code volume} from 0 to 1; {@code cut}: stops what is playing instead of sounding with it. */
    public static void play(ClientSound sound, float volume, boolean cut) {
        if (sound == null || volume <= 0f) return;
        long id = UNCUTTABLE;
        if (cut) {
            id = GENERATION.incrementAndGet();
            stopAll();
        }
        long generation = id;
        POOL.execute(() -> run(sound, Math.min(volume, 1f), generation));
    }

    /** Silences the cuttable sounds playing. */
    public static void stopAll() {
        for (SourceDataLine line : LINES) {
            LINES.remove(line);
            try {
                // flush drops what the card buffered and frees the old thread's write.
                line.stop();
                line.flush();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void run(ClientSound sound, float volume, long id) {
        SourceDataLine line = null;
        try {
            SoundDecoder.Decoded decoded = sound.data();
            if (decoded == null || superseded(id)) return;
            AudioFormat format = decoded.format();
            byte[] pcm = scale(decoded.pcm(), volume);

            line = (SourceDataLine) AudioSystem.getLine(new DataLine.Info(SourceDataLine.class, format));
            line.open(format);
            line.start();
            // Opening takes a few ms; another sound may have come meanwhile.
            if (superseded(id)) return;
            // Only cuttable lines go in: a stopped line that keeps being written blocks its thread for good.
            if (id != UNCUTTABLE) LINES.add(line);

            int chunk = Math.max(2, format.getFrameSize() * CHUNK_FRAMES);
            for (int offset = 0; offset < pcm.length; offset += chunk) {
                if (superseded(id)) return;
                line.write(pcm, offset, Math.min(chunk, pcm.length - offset));
            }
            if (!superseded(id)) line.drain();
        } catch (Throwable throwable) {
            // No audio device, or a format the card refuses: it is only a sound.
            Log.warn("Sounds: could not play {}: {}", sound.getId(), throwable.toString());
        } finally {
            if (line != null) {
                LINES.remove(line);
                try {
                    line.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static boolean superseded(long id) {
        return id != UNCUTTABLE && id != GENERATION.get();
    }

    /** The volume goes on the samples: a line's gain control is optional and not every driver has one. */
    private static byte[] scale(byte[] source, float volume) {
        if (volume >= 0.999f) return source;
        byte[] pcm = new byte[source.length];
        for (int i = 0; i + 1 < source.length; i += 2) {
            int sample = (short) ((source[i] & 0xFF) | (source[i + 1] << 8));
            sample = (int) (sample * volume);
            pcm[i] = (byte) (sample & 0xFF);
            pcm[i + 1] = (byte) ((sample >> 8) & 0xFF);
        }
        return pcm;
    }
}
