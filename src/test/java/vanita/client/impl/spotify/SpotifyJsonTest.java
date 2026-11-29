package vanita.client.impl.spotify;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpotifyJsonTest {

    private static JsonObject load(String name) throws IOException {
        try (InputStream in = SpotifyJsonTest.class.getResourceAsStream("/spotify/" + name)) {
            return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test
    void playerReadsTrackDeviceAndModes() throws IOException {
        SpotifyJson.Playback playback = SpotifyJson.playback(load("player.json"), 5000);
        SpotifyJson.Track track = playback.track();
        assertEquals("spotify:track:t1", track.uri());
        assertEquals("Midnight City", track.name());
        assertEquals("M83, Guest", track.artists());
        assertEquals("https://i.scdn.co/image/64", track.smallImage());
        assertEquals("https://i.scdn.co/image/300", track.largeImage());
        assertEquals(243000, track.durationMs());
        assertTrue(playback.playing());
        assertTrue(playback.shuffle());
        assertEquals("context", playback.repeat());
        assertEquals(64, playback.volume());
        assertEquals("DESKTOP-PC", playback.deviceName());
        assertEquals(61000, playback.progressMs());
    }

    @Test
    void progressMovesOnOnlyWhilePlaying() throws IOException {
        SpotifyJson.Playback playback = SpotifyJson.playback(load("player.json"), 5000);
        assertEquals(63000, playback.progressAt(7000));
        assertEquals(243000, playback.progressAt(10_000_000));
        assertEquals(61000, playback.withPlaying(false, 5000).progressAt(9000));
    }

    @Test
    void playerWithoutItemHasNoTrack() throws IOException {
        SpotifyJson.Playback playback = SpotifyJson.playback(load("player_no_item.json"), 0);
        assertNull(playback.track());
        assertFalse(playback.playing());
        assertEquals(-1, playback.volume());
        assertEquals(0, playback.progressMs());
        assertEquals("off", playback.repeat());
    }

    @Test
    void episodeShowsTheShowAsArtist() throws IOException {
        SpotifyJson.Track track = SpotifyJson.playback(load("player_episode.json"), 0).track();
        assertEquals("Episode One", track.name());
        assertEquals("The Show", track.artists());
        assertEquals("https://i.scdn.co/image/ep640", track.smallImage());
        assertEquals("https://i.scdn.co/image/ep640", track.largeImage());
    }

    @Test
    void queueSkipsNulls() throws IOException {
        List<SpotifyJson.Track> queue = SpotifyJson.queue(load("queue.json"));
        assertEquals(2, queue.size());
        assertEquals("Next One", queue.get(0).name());
        assertEquals("Pod", queue.get(1).artists());
        assertNull(queue.get(1).smallImage());
    }

    @Test
    void playlistsReadTotalsAndImages() throws IOException {
        List<SpotifyJson.Playlist> playlists = SpotifyJson.playlists(load("playlists.json"));
        assertEquals(3, playlists.size());
        assertEquals("https://mosaic.scdn.co/p1", playlists.get(0).imageUrl());
        assertEquals(12, playlists.get(0).total());
        assertNull(playlists.get(1).imageUrl());
        assertEquals(7, playlists.get(2).total());
    }

    @Test
    void playlistTracksTakeTrackOrItem() throws IOException {
        List<SpotifyJson.Track> tracks = SpotifyJson.itemTracks(load("playlist_tracks.json"));
        assertEquals(2, tracks.size());
        assertEquals("First", tracks.get(0).name());
        assertEquals("Second", tracks.get(1).name());
    }

    @Test
    void searchReadsTracks() throws IOException {
        List<SpotifyJson.Track> found = SpotifyJson.search(load("search.json"));
        assertEquals(2, found.size());
        assertEquals("https://i.scdn.co/image/s300", found.get(0).smallImage());
        assertEquals("", found.get(1).artists());
    }

    @Test
    void displayNameFallsBackToId() {
        assertEquals("Ana", SpotifyJson.displayName(JsonParser.parseString("{\"display_name\":\"Ana\",\"id\":\"a1\"}").getAsJsonObject()));
        assertEquals("a1", SpotifyJson.displayName(JsonParser.parseString("{\"display_name\":null,\"id\":\"a1\"}").getAsJsonObject()));
    }
}
