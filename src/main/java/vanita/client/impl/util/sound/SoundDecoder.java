package vanita.client.impl.util.sound;

import net.minecraft.client.sounds.JOrbisAudioStream;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * An audio file to raw 16-bit PCM. Ogg goes through the game's own Vorbis decoder ({@link JOrbisAudioStream}, which
 * takes any stream), wav through the JDK.
 */
final class SoundDecoder {

    /** Signed 16-bit little-endian PCM in {@code format}. */
    record Decoded(AudioFormat format, byte[] pcm) {}

    private SoundDecoder() {
    }

    static boolean isSupported(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        return lower.endsWith(".ogg") || lower.endsWith(".wav");
    }

    static Decoded decode(Path file) throws Exception {
        return file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ogg") ? decodeOgg(file) : decodeWav(file);
    }

    private static Decoded decodeOgg(Path file) throws Exception {
        try (InputStream input = new BufferedInputStream(Files.newInputStream(file));
             JOrbisAudioStream stream = new JOrbisAudioStream(input)) {
            AudioFormat source = stream.getFormat();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            // Floats from -1 to 1, interleaved by channel; readChunk is false at the end.
            while (stream.readChunk(value -> {
                int sample = (int) (Math.max(-1f, Math.min(1f, value)) * Short.MAX_VALUE);
                out.write(sample & 0xFF);
                out.write((sample >> 8) & 0xFF);
            })) {
            }
            return new Decoded(pcm(source.getSampleRate(), source.getChannels()), out.toByteArray());
        }
    }

    private static Decoded decodeWav(Path file) throws Exception {
        try (AudioInputStream input = AudioSystem.getAudioInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            AudioFormat source = input.getFormat();
            AudioFormat target = pcm(source.getSampleRate(), source.getChannels());
            // 8-bit and float wavs exist; converting puts every sound in one format for the player's volume.
            try (AudioInputStream converted = AudioSystem.isConversionSupported(target, source)
                    ? AudioSystem.getAudioInputStream(target, input) : input) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int read;
                while ((read = converted.read(chunk)) > 0) out.write(chunk, 0, read);
                return new Decoded(converted.getFormat(), out.toByteArray());
            }
        }
    }

    private static AudioFormat pcm(float sampleRate, int channels) {
        return new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, sampleRate, 16, channels, channels * 2, sampleRate, false);
    }
}
