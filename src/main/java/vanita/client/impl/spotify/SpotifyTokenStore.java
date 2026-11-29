package vanita.client.impl.spotify;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import vanita.client.EntryPoint;
import vanita.client.impl.util.log.Log;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The Spotify refresh token on disk, {@code {"refreshToken": "…"}}. The file is a secret: its content is never
 * logged, and errors name only the exception class.
 */
public final class SpotifyTokenStore {

    private final Path file;

    public SpotifyTokenStore(Path file) {
        this.file = file;
    }

    /** {@code <gameDir>/vanita/spotify.json}. */
    public static SpotifyTokenStore standard() {
        return new SpotifyTokenStore(MC.gameDirectory.toPath().resolve(EntryPoint.MOD_ID).resolve("spotify.json"));
    }

    /** The saved refresh token, or null when there is none or the file cannot be read. */
    public String load() {
        if (!Files.isRegularFile(file)) return null;
        try {
            JsonElement token = JsonParser.parseString(Files.readString(file)).getAsJsonObject().get("refreshToken");
            if (token == null || token.isJsonNull() || token.getAsString().isEmpty()) return null;
            return token.getAsString();
        } catch (IOException | RuntimeException e) {
            Log.error("Could not read the Spotify login file: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    public void save(String refreshToken) {
        try {
            Files.createDirectories(file.getParent());
            JsonObject json = new JsonObject();
            json.addProperty("refreshToken", refreshToken);
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, json.toString());
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Log.error("Could not save the Spotify login file: {}", e.getClass().getSimpleName());
        }
    }

    public void delete() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            Log.error("Could not delete the Spotify login file: {}", e.getClass().getSimpleName());
        }
    }
}
