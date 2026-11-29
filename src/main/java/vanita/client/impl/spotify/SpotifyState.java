package vanita.client.impl.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import vanita.client.impl.spotify.SpotifyApi.Outcome;
import vanita.client.impl.spotify.SpotifyApi.Response;
import vanita.client.impl.spotify.SpotifyJson.Playback;
import vanita.client.impl.spotify.SpotifyJson.Playlist;
import vanita.client.impl.spotify.SpotifyJson.Track;
import vanita.client.impl.util.log.Log;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Everything the Spotify page and widgets show, kept fresh by one background thread. The render thread only reads
 * the volatile fields and queues commands; every network call runs on that thread.
 */
public final class SpotifyState {

    public enum Status { DISCONNECTED, CONNECTING, CONNECTED }

    /** The "Liked Songs" entry on top of the playlists. */
    public static final Playlist LIKED = new Playlist("", "", "Liked Songs", null, 0);

    private static final long TICK_MS = 250;
    private static final long PAGE_POLL_MS = 1000;
    private static final long HUD_POLL_MS = 5000;
    /** A render that asked for data within this long still counts as watching. */
    private static final long DEMAND_MS = 1000;
    private static final long AFTER_COMMAND_MS = 300;
    private static final long MESSAGE_MS = 4000;
    private static final long PLAYLISTS_MS = 60_000;
    /** The access token is renewed this long before it runs out. */
    private static final long REFRESH_EARLY_MS = 60_000;
    private static final int MAX_URIS = 50;

    private static SpotifyState instance;

    public static synchronized SpotifyState get() {
        if (instance == null) instance = new SpotifyState();
        return instance;
    }

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private final ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread worker = new Thread(task, "Vanita Spotify");
        worker.setDaemon(true);
        return worker;
    });
    private final SpotifyAuth auth = new SpotifyAuth();
    private final SpotifyApi api = new SpotifyApi(http, this::accessToken);

    // Only touched on the Spotify thread.
    private SpotifyTokenStore store;
    private String clientId = "";
    private String accessToken;
    private String refreshToken;
    private long expiresAt;
    private long nextPollAt;
    private long blockedUntil;
    private long playlistsAt;
    private boolean watched;

    private volatile boolean started;
    private volatile Status status = Status.DISCONNECTED;
    private volatile String userName = "";
    private volatile Playback playback;
    private volatile List<Track> queue = List.of();
    private volatile List<Playlist> playlists = List.of();
    private volatile Playlist openPlaylist;
    private volatile List<Track> openTracks = List.of();
    private volatile boolean loadingTracks;
    private volatile List<Track> searchResults = List.of();
    private volatile boolean searching;
    private volatile String message = "";
    private volatile boolean messageIsError;
    private volatile long messageAt;
    private volatile long pageDemandAt;
    private volatile long hudDemandAt;

    private SpotifyState() {
        thread.scheduleWithFixedDelay(this::tick, TICK_MS, TICK_MS, TimeUnit.MILLISECONDS);
    }

    public Status status() { return status; }
    public String userName() { return userName; }
    public Playback playback() { return playback; }
    public List<Track> queue() { return queue; }
    public List<Playlist> playlists() { return playlists; }
    public Playlist openPlaylist() { return openPlaylist; }
    public List<Track> openTracks() { return openTracks; }
    public boolean loadingTracks() { return loadingTracks; }
    public List<Track> searchResults() { return searchResults; }
    public boolean searching() { return searching; }
    public boolean messageIsError() { return messageIsError; }

    /** The banner text, empty once it is older than four seconds. */
    public String message(long now) {
        return now - messageAt < MESSAGE_MS ? message : "";
    }

    public void showError(String text) {
        message = text;
        messageIsError = true;
        messageAt = System.currentTimeMillis();
    }

    public void showInfo(String text) {
        message = text;
        messageIsError = false;
        messageAt = System.currentTimeMillis();
    }

    /** The page is on screen: update every second, with the queue. */
    public void demandPage() {
        pageDemandAt = System.currentTimeMillis();
    }

    /** A widget shows the song: update every five seconds. */
    public void demandHud() {
        hudDemandAt = System.currentTimeMillis();
    }

    /** Called by whatever draws Spotify: the first call with a Client ID picks a saved login back up. */
    public void ensureStarted(String clientId) {
        if (started || clientId.isEmpty()) return;
        started = true;
        run(() -> {
            this.clientId = clientId;
            String saved = store().load();
            if (saved == null) return;
            refreshToken = saved;
            status = Status.CONNECTED;
            loadAccount();
        });
    }

    public void connect(String clientId) {
        if (status != Status.DISCONNECTED || clientId.isEmpty()) return;
        status = Status.CONNECTING;
        message = "";
        started = true;
        run(() -> {
            this.clientId = clientId;
            auth.login(http, clientId,
                    tokens -> run(() -> {
                        accept(tokens);
                        status = Status.CONNECTED;
                        loadAccount();
                    }),
                    error -> run(() -> {
                        if (status == Status.CONNECTING) status = Status.DISCONNECTED;
                        if (error != null) showError(error);
                    }));
        });
    }

    public void cancelConnect() {
        auth.cancel();
        if (status == Status.CONNECTING) status = Status.DISCONNECTED;
    }

    /** Forgets the login: the token file is deleted. */
    public void disconnect() {
        auth.cancel();
        run(this::forget);
    }

    public void playPause() {
        Playback current = playback;
        boolean play = current == null || !current.playing();
        if (current != null) playback = current.withPlaying(play, System.currentTimeMillis());
        command("PUT", play ? "/me/player/play" : "/me/player/pause", null);
    }

    public void next() {
        command("POST", "/me/player/next", null);
    }

    public void previous() {
        command("POST", "/me/player/previous", null);
    }

    public void seek(int positionMs) {
        Playback current = playback;
        if (current != null) playback = current.withProgress(positionMs, System.currentTimeMillis());
        command("PUT", "/me/player/seek?position_ms=" + Math.max(0, positionMs), null);
    }

    public void toggleShuffle() {
        Playback current = playback;
        if (current == null) return;
        boolean shuffle = !current.shuffle();
        playback = current.withShuffle(shuffle);
        command("PUT", "/me/player/shuffle?state=" + shuffle, null);
    }

    public void cycleRepeat() {
        Playback current = playback;
        if (current == null) return;
        String next = switch (current.repeat()) {
            case "off" -> "context";
            case "context" -> "track";
            default -> "off";
        };
        playback = current.withRepeat(next);
        command("PUT", "/me/player/repeat?state=" + next, null);
    }

    public void volume(int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        Playback current = playback;
        if (current != null) playback = current.withVolume(clamped);
        command("PUT", "/me/player/volume?volume_percent=" + clamped, null);
    }

    /** Plays {@code trackUri} inside the playlist or album {@code contextUri}, so the rest follows it. */
    public void playInContext(String contextUri, String trackUri) {
        JsonObject body = new JsonObject();
        body.addProperty("context_uri", contextUri);
        JsonObject offset = new JsonObject();
        offset.addProperty("uri", trackUri);
        body.add("offset", offset);
        command("PUT", "/me/player/play", body.toString());
    }

    /** Plays a loose list (Liked Songs, search results) from {@code index}, up to 50 songs. */
    public void playList(List<Track> tracks, int index) {
        if (index < 0 || index >= tracks.size()) return;
        int from = tracks.size() <= MAX_URIS ? 0 : index;
        List<Track> window = tracks.subList(from, Math.min(tracks.size(), from + MAX_URIS));
        JsonObject body = new JsonObject();
        JsonArray uris = new JsonArray();
        for (Track track : window) uris.add(track.uri());
        body.add("uris", uris);
        JsonObject offset = new JsonObject();
        offset.addProperty("position", index - from);
        body.add("offset", offset);
        command("PUT", "/me/player/play", body.toString());
    }

    public void addToQueue(Track track) {
        run(() -> {
            Response response = api.call("POST", "/me/player/queue?uri=" + SpotifyAuth.encode(track.uri()), null);
            if (handle(response)) showInfo("Added to queue: " + track.name());
            nextPollAt = System.currentTimeMillis() + AFTER_COMMAND_MS;
        });
    }

    public void openPlaylist(Playlist playlist) {
        openPlaylist = playlist;
        openTracks = List.of();
        loadingTracks = true;
        run(() -> {
            Response response;
            if (playlist == LIKED) {
                response = api.call("GET", "/me/tracks?limit=50", null);
            } else {
                response = api.call("GET", "/playlists/" + playlist.id() + "/tracks?limit=100", null);
                if (!response.ok() && response.outcome() != Outcome.RATE_LIMITED && response.outcome() != Outcome.OFFLINE) {
                    response = api.call("GET", "/playlists/" + playlist.id() + "/items?limit=50", null);
                }
            }
            if (openPlaylist != playlist) return;
            JsonObject json = response.json();
            if (handle(response) && json != null) openTracks = SpotifyJson.itemTracks(json);
            loadingTracks = false;
        });
    }

    public void closePlaylist() {
        openPlaylist = null;
        openTracks = List.of();
        loadingTracks = false;
    }

    public void search(String query) {
        searching = true;
        run(() -> {
            Response response = api.call("GET", "/search?type=track&limit=10&q=" + SpotifyAuth.encode(query), null);
            JsonObject json = response.json();
            searchResults = handle(response) && json != null ? SpotifyJson.search(json) : List.of();
            searching = false;
        });
    }

    private void command(String method, String path, String body) {
        run(() -> {
            handle(api.call(method, path, body));
            nextPollAt = System.currentTimeMillis() + AFTER_COMMAND_MS;
        });
    }

    /** True for a success; otherwise shows why, and backs off after a 429. */
    private boolean handle(Response response) {
        if (response.ok()) return true;
        if (response.outcome() == Outcome.RATE_LIMITED) {
            blockedUntil = System.currentTimeMillis() + Math.max(1, response.retryAfterSec()) * 1000;
        }
        showError(SpotifyApi.message(response.outcome()));
        return false;
    }

    private void tick() {
        try {
            if (status != Status.CONNECTED) return;
            long now = System.currentTimeMillis();
            boolean page = now - pageDemandAt < DEMAND_MS;
            boolean hud = now - hudDemandAt < DEMAND_MS;
            if (!page && !hud) {
                watched = false;
                return;
            }
            if (!watched) {
                // Something just started watching: no waiting for the old schedule.
                watched = true;
                nextPollAt = 0;
            }
            if (now < blockedUntil || now < nextPollAt) return;
            nextPollAt = now + (page ? PAGE_POLL_MS : HUD_POLL_MS);
            poll(page);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            // A thrown exception would end the schedule for good.
            Log.error("Spotify update failed: {}", e.getClass().getSimpleName());
        }
    }

    private void poll(boolean page) throws InterruptedException {
        Response player = api.call("GET", "/me/player", null);
        if (player.outcome() == Outcome.NO_CONTENT) {
            playback = null;
        } else if (handle(player)) {
            JsonObject json = player.json();
            playback = json == null ? null : SpotifyJson.playback(json, System.currentTimeMillis());
        }
        if (!page || status != Status.CONNECTED) return;
        Response next = api.call("GET", "/me/player/queue", null);
        JsonObject json = next.json();
        if (next.ok() && json != null) queue = SpotifyJson.queue(json);
        if (System.currentTimeMillis() - playlistsAt > PLAYLISTS_MS) loadPlaylists();
    }

    private void loadAccount() throws InterruptedException {
        Response me = api.call("GET", "/me", null);
        JsonObject json = me.json();
        if (me.ok() && json != null) userName = SpotifyJson.displayName(json);
        else handle(me);
        if (status == Status.CONNECTED) loadPlaylists();
        nextPollAt = 0;
    }

    private void loadPlaylists() throws InterruptedException {
        playlistsAt = System.currentTimeMillis();
        Response response = api.call("GET", "/me/playlists?limit=50", null);
        JsonObject json = response.json();
        if (handle(response) && json != null) playlists = SpotifyJson.playlists(json);
    }

    /** The access token for a call, renewed when it is about to run out or after a 401. Spotify thread. */
    private String accessToken(boolean fresh) throws IOException, InterruptedException {
        if (refreshToken == null) return null;
        if (!fresh && accessToken != null && System.currentTimeMillis() < expiresAt - REFRESH_EARLY_MS) return accessToken;
        try {
            accept(SpotifyAuth.refresh(http, clientId, refreshToken));
            return accessToken;
        } catch (SpotifyAuth.TokenException e) {
            if (e.status == 400 || e.status == 401) {
                // The login was revoked or the Client ID changed: it cannot come back by itself.
                forget();
                showError("Spotify login expired, connect again");
                return null;
            }
            throw e;
        }
    }

    private void accept(SpotifyAuth.Tokens tokens) {
        accessToken = tokens.access();
        expiresAt = tokens.expiresAtMs();
        if (tokens.refresh() != null && !tokens.refresh().equals(refreshToken)) {
            refreshToken = tokens.refresh();
            store().save(refreshToken);
        }
    }

    private void forget() {
        store().delete();
        accessToken = null;
        refreshToken = null;
        status = Status.DISCONNECTED;
        userName = "";
        playback = null;
        queue = List.of();
        playlists = List.of();
        openPlaylist = null;
        openTracks = List.of();
        searchResults = List.of();
    }

    private SpotifyTokenStore store() {
        if (store == null) store = SpotifyTokenStore.standard();
        return store;
    }

    private interface Task {
        void run() throws Exception;
    }

    private void run(Task task) {
        thread.execute(() -> {
            try {
                task.run();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                Log.error("Spotify: {}", e.getClass().getSimpleName());
            }
        });
    }
}
