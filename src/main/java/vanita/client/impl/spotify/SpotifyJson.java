package vanita.client.impl.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** Spotify Web API answers turned into small records. Pure functions; a missing or null field gets a default. */
public final class SpotifyJson {

    private SpotifyJson() {
    }

    public record Track(String id, String uri, String name, String artists, String smallImage, String largeImage, int durationMs) {
    }

    public record Playback(Track track, boolean playing, int progressMs, boolean shuffle, String repeat, int volume,
                           String deviceName, long fetchedAtMs) {

        /** Where the song is now: the fetched position moved on by the time since, while it plays. */
        public int progressAt(long nowMs) {
            if (track == null) return 0;
            long at = playing ? progressMs + (nowMs - fetchedAtMs) : progressMs;
            return (int) Math.max(0, Math.min(track.durationMs(), at));
        }

        public Playback withPlaying(boolean playing, long nowMs) {
            return new Playback(track, playing, progressAt(nowMs), shuffle, repeat, volume, deviceName, nowMs);
        }

        public Playback withProgress(int progressMs, long nowMs) {
            return new Playback(track, playing, progressMs, shuffle, repeat, volume, deviceName, nowMs);
        }

        public Playback withShuffle(boolean shuffle) {
            return new Playback(track, playing, progressMs, shuffle, repeat, volume, deviceName, fetchedAtMs);
        }

        public Playback withRepeat(String repeat) {
            return new Playback(track, playing, progressMs, shuffle, repeat, volume, deviceName, fetchedAtMs);
        }

        public Playback withVolume(int volume) {
            return new Playback(track, playing, progressMs, shuffle, repeat, volume, deviceName, fetchedAtMs);
        }
    }

    public record Playlist(String id, String uri, String name, String imageUrl, int total) {
    }

    public static Playback playback(JsonObject json, long nowMs) {
        JsonObject device = object(json, "device");
        return new Playback(track(json.get("item")), bool(json, "is_playing"), integer(json, "progress_ms", 0),
                bool(json, "shuffle_state"), string(json, "repeat_state", "off"),
                device == null ? -1 : integer(device, "volume_percent", -1),
                device == null ? "" : string(device, "name", ""), nowMs);
    }

    /** A track or a podcast episode; null for a JSON null. */
    public static Track track(JsonElement element) {
        if (element == null || !element.isJsonObject()) return null;
        JsonObject json = element.getAsJsonObject();
        JsonArray images;
        String artists;
        if ("episode".equals(string(json, "type", ""))) {
            JsonObject show = object(json, "show");
            artists = show == null ? "" : string(show, "name", "");
            images = array(json, "images");
        } else {
            artists = names(array(json, "artists"));
            JsonObject album = object(json, "album");
            images = album == null ? null : array(album, "images");
        }
        return new Track(string(json, "id", ""), string(json, "uri", ""), string(json, "name", ""), artists,
                image(images, 64, true), image(images, 300, false), integer(json, "duration_ms", 0));
    }

    public static List<Track> queue(JsonObject json) {
        return tracks(array(json, "queue"));
    }

    /** Saved tracks and playlist items: each entry holds its track under "track" (or "item"). */
    public static List<Track> itemTracks(JsonObject json) {
        List<Track> out = new ArrayList<>();
        JsonArray items = array(json, "items");
        if (items == null) return out;
        for (JsonElement entry : items) {
            if (!entry.isJsonObject()) continue;
            JsonObject item = entry.getAsJsonObject();
            Track track = track(item.has("track") ? item.get("track") : item.get("item"));
            if (track != null && !track.uri().isEmpty()) out.add(track);
        }
        return out;
    }

    public static List<Track> search(JsonObject json) {
        JsonObject tracks = object(json, "tracks");
        return tracks == null ? List.of() : tracks(array(tracks, "items"));
    }

    public static List<Playlist> playlists(JsonObject json) {
        List<Playlist> out = new ArrayList<>();
        JsonArray items = array(json, "items");
        if (items == null) return out;
        for (JsonElement entry : items) {
            if (!entry.isJsonObject()) continue;
            JsonObject playlist = entry.getAsJsonObject();
            JsonObject count = object(playlist, "tracks");
            if (count == null) count = object(playlist, "items");
            out.add(new Playlist(string(playlist, "id", ""), string(playlist, "uri", ""), string(playlist, "name", ""),
                    image(array(playlist, "images"), 64, true), count == null ? 0 : integer(count, "total", 0)));
        }
        return out;
    }

    public static String displayName(JsonObject json) {
        String name = string(json, "display_name", "");
        return name.isEmpty() ? string(json, "id", "") : name;
    }

    private static List<Track> tracks(JsonArray array) {
        List<Track> out = new ArrayList<>();
        if (array == null) return out;
        for (JsonElement element : array) {
            Track track = track(element);
            if (track != null) out.add(track);
        }
        return out;
    }

    private static String names(JsonArray artists) {
        if (artists == null) return "";
        StringBuilder out = new StringBuilder();
        for (JsonElement artist : artists) {
            if (!artist.isJsonObject()) continue;
            String name = string(artist.getAsJsonObject(), "name", "");
            if (name.isEmpty()) continue;
            if (!out.isEmpty()) out.append(", ");
            out.append(name);
        }
        return out.toString();
    }

    /**
     * The image closest to {@code target} px wide ({@code atLeast}: the smallest one at least that wide), else the
     * largest; an image without a width (playlist mosaics) is the last resort.
     */
    static String image(JsonArray images, int target, boolean atLeast) {
        if (images == null) return null;
        String fallback = null;
        String best = null;
        String largestUrl = null;
        int bestScore = Integer.MAX_VALUE;
        int largest = -1;
        for (JsonElement element : images) {
            if (!element.isJsonObject()) continue;
            JsonObject image = element.getAsJsonObject();
            String url = string(image, "url", "");
            if (url.isEmpty()) continue;
            if (fallback == null) fallback = url;
            int width = integer(image, "width", 0);
            if (width <= 0) continue;
            if (width > largest) {
                largest = width;
                largestUrl = url;
            }
            if (atLeast && width < target) continue;
            int score = Math.abs(width - target);
            if (score < bestScore) {
                bestScore = score;
                best = url;
            }
        }
        if (best != null) return best;
        return largestUrl != null ? largestUrl : fallback;
    }

    private static JsonElement value(JsonObject json, String key) {
        JsonElement element = json.get(key);
        return element == null || element.isJsonNull() ? null : element;
    }

    private static String string(JsonObject json, String key, String fallback) {
        JsonElement element = value(json, key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : fallback;
    }

    private static int integer(JsonObject json, String key, int fallback) {
        JsonElement element = value(json, key);
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber() ? element.getAsInt() : fallback;
    }

    private static boolean bool(JsonObject json, String key) {
        JsonElement element = value(json, key);
        return element != null && element.isJsonPrimitive() && element.getAsBoolean();
    }

    private static JsonObject object(JsonObject json, String key) {
        JsonElement element = value(json, key);
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    private static JsonArray array(JsonObject json, String key) {
        JsonElement element = value(json, key);
        return element != null && element.isJsonArray() ? element.getAsJsonArray() : null;
    }
}
