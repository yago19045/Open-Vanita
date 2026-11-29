package vanita.client.impl.util.sound;

import lombok.Getter;
import vanita.client.impl.util.log.Log;

import java.nio.file.Path;

/**
 * An audio file of the sound folder. It is decoded the first time it plays and kept from then on; a file that fails to
 * decode is marked and never tried again, so a broken file does not decode on every hover.
 */
public final class ClientSound {
    @Getter
    private final String pack;
    @Getter
    private final String name;
    private final Path file;

    private SoundDecoder.Decoded decoded;
    private boolean failed;

    ClientSound(String pack, String name, Path file) {
        this.pack = pack;
        this.name = name;
        this.file = file;
    }

    /** What the config keeps: {@code pack/name}. */
    public String getId() {
        return pack + "/" + name;
    }

    /** The decoded PCM, or null when the file cannot be read. */
    synchronized SoundDecoder.Decoded data() {
        if (decoded != null || failed) return decoded;
        try {
            decoded = SoundDecoder.decode(file);
            if (decoded.pcm().length == 0) throw new IllegalStateException("no audio data");
        } catch (Throwable throwable) {
            failed = true;
            Log.warn("Sounds: could not decode {}: {}", file, throwable.toString());
        }
        return decoded;
    }
}
