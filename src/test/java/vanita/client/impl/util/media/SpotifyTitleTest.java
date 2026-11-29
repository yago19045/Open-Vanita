package vanita.client.impl.util.media;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpotifyTitleTest {

    @Test
    void playingTitleIsTheSong() {
        assertEquals(Optional.of("Daft Punk - One More Time"), SpotifyTitle.song("Daft Punk - One More Time"));
    }

    @Test
    void keepsAccentsAndTrimsWhitespace() {
        assertEquals(Optional.of("Anitta - Envolver"), SpotifyTitle.song("  Anitta - Envolver "));
        assertEquals(Optional.of("Legião Urbana - Tempo Perdido"), SpotifyTitle.song("Legião Urbana - Tempo Perdido"));
    }

    @Test
    void pausedOrIdleTitlesAreNotSongs() {
        assertEquals(Optional.empty(), SpotifyTitle.song("Spotify"));
        assertEquals(Optional.empty(), SpotifyTitle.song("Spotify Premium"));
        assertEquals(Optional.empty(), SpotifyTitle.song("Spotify Free"));
        assertEquals(Optional.empty(), SpotifyTitle.song("Advertisement"));
    }

    @Test
    void helperWindowsWithoutASeparatorAreIgnored() {
        assertEquals(Optional.empty(), SpotifyTitle.song(""));
        assertEquals(Optional.empty(), SpotifyTitle.song(null));
        assertEquals(Optional.empty(), SpotifyTitle.song("GDI+ Window (Spotify.exe)"));
    }
}
