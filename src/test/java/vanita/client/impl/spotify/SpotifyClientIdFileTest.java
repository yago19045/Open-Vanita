package vanita.client.impl.spotify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpotifyClientIdFileTest {

    @TempDir
    Path dir;

    @Test
    void savedIdLoadsBackAndANewOneReplacesIt() {
        SpotifyClientIdFile file = new SpotifyClientIdFile(dir.resolve("vanita").resolve("spotify-client-id.txt"));
        file.save(" first-id ");
        assertEquals("first-id", file.load());
        file.save("second-id");
        assertEquals("second-id", file.load());
    }

    @Test
    void missingFileGivesNothing() {
        assertEquals("", new SpotifyClientIdFile(dir.resolve("none.txt")).load());
    }
}
