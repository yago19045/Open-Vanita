package vanita.client.impl.util.media;

import java.util.Optional;

/**
 * The Spotify desktop app titles its main window "Artist - Song" while playing and
 * "Spotify", "Spotify Premium" etc. while paused, so the title alone tells what is on.
 */
public final class SpotifyTitle {

    private SpotifyTitle() {}

    public static Optional<String> song(String windowTitle) {
        if (windowTitle == null) return Optional.empty();
        String title = windowTitle.strip();
        if (!title.contains(" - ")) return Optional.empty();
        return Optional.of(title);
    }
}
