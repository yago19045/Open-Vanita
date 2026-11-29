package vanita.client.impl.spotify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class SpotifyTokenStoreTest {

    @TempDir
    Path dir;

    @Test
    void savedTokenLoadsBack() {
        SpotifyTokenStore store = new SpotifyTokenStore(dir.resolve("vanita").resolve("spotify.json"));
        store.save("refresh-1");
        assertEquals("refresh-1", store.load());
        store.save("refresh-2");
        assertEquals("refresh-2", store.load());
    }

    @Test
    void missingFileGivesNothing() {
        assertNull(new SpotifyTokenStore(dir.resolve("none.json")).load());
    }

    @Test
    void deleteRemovesTheFile() {
        Path file = dir.resolve("spotify.json");
        SpotifyTokenStore store = new SpotifyTokenStore(file);
        store.save("x");
        store.delete();
        assertFalse(Files.exists(file));
        assertNull(store.load());
    }
}
