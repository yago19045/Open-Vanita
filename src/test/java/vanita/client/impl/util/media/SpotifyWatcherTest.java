package vanita.client.impl.util.media;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpotifyWatcherTest {

    @Test
    void recognisesTheDesktopAppExecutable() {
        assertTrue(SpotifyWatcher.isSpotifyExecutable("C:/Users/me/AppData/Roaming/Spotify/Spotify.exe".replace('/', java.io.File.separatorChar)));
        assertTrue(SpotifyWatcher.isSpotifyExecutable("spotify.exe"));
    }

    @Test
    void ignoresOtherExecutables() {
        assertFalse(SpotifyWatcher.isSpotifyExecutable("C:/Program Files/Other/NotSpotify.exe".replace('/', java.io.File.separatorChar)));
        assertFalse(SpotifyWatcher.isSpotifyExecutable("C:/Spotify/SpotifyLauncher.exe".replace('/', java.io.File.separatorChar)));
    }
}
