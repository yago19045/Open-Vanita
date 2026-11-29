package vanita.client.impl.spotify;

import vanita.client.EntryPoint;
import vanita.client.impl.util.log.Log;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The Spotify Client ID on disk, as plain text. It lives outside the config so it survives restarts and config
 * switches; Disconnect keeps it, a new one from the Spotify page replaces it.
 */
public final class SpotifyClientIdFile {

    private final Path file;

    public SpotifyClientIdFile(Path file) {
        this.file = file;
    }

    /** {@code <gameDir>/vanita/spotify-client-id.txt}. */
    public static SpotifyClientIdFile standard() {
        return new SpotifyClientIdFile(MC.gameDirectory.toPath().resolve(EntryPoint.MOD_ID).resolve("spotify-client-id.txt"));
    }

    /** The saved Client ID, or "" when there is none or the file cannot be read. */
    public String load() {
        if (!Files.isRegularFile(file)) return "";
        try {
            return Files.readString(file).trim();
        } catch (IOException e) {
            Log.error("Could not read the Spotify Client ID file: {}", e.getClass().getSimpleName());
            return "";
        }
    }

    public void save(String clientId) {
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, clientId.trim());
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Log.error("Could not save the Spotify Client ID file: {}", e.getClass().getSimpleName());
        }
    }
}
