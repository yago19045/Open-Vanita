package vanita.client.impl.spotify;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.Blaze3D;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * The Spotify login: Authorization Code with PKCE through a one-shot server on 127.0.0.1, and the token refresh.
 * Nothing here logs a token, a code or a response body.
 */
public final class SpotifyAuth {

    public static final int PORT = 43821;
    public static final String REDIRECT_URI = "http://127.0.0.1:" + PORT + "/callback";
    public static final String SCOPES = "user-read-playback-state user-modify-playback-state user-read-currently-playing "
            + "playlist-read-private playlist-read-collaborative user-library-read";
    static final String AUTHORIZE_URL = "https://accounts.spotify.com/authorize";
    static final String TOKEN_URL = "https://accounts.spotify.com/api/token";
    static final long LOGIN_TIMEOUT_MS = 180_000;

    /** An access token, the refresh token that renews it, and when the access token runs out. */
    public record Tokens(String access, String refresh, long expiresAtMs) {
    }

    /** What the browser brought back: a code, or why there is none. */
    public record Callback(String code, String error) {
    }

    /** The token endpoint said no; {@code status} tells a revoked login (400/401) from an outage. */
    public static final class TokenException extends IOException {
        public final int status;

        TokenException(int status) {
            super("Spotify token endpoint answered HTTP " + status);
            this.status = status;
        }
    }

    private HttpServer server;
    private ExecutorService handlers;
    private AtomicBoolean finished;

    public static String authorizeUrl(String clientId, String challenge, String state) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("response_type", "code");
        query.put("client_id", clientId);
        query.put("redirect_uri", REDIRECT_URI);
        query.put("code_challenge_method", "S256");
        query.put("code_challenge", challenge);
        query.put("scope", SCOPES);
        query.put("state", state);
        return AUTHORIZE_URL + "?" + form(query);
    }

    /** {@code a=1&b=2}, each part percent-encoded (a space becomes %20). */
    public static String form(Map<String, String> values) {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (!out.isEmpty()) out.append('&');
            out.append(encode(entry.getKey())).append('=').append(encode(entry.getValue()));
        }
        return out.toString();
    }

    public static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    public static Map<String, String> parseQuery(String raw) {
        Map<String, String> out = new HashMap<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            String value = eq < 0 ? "" : pair.substring(eq + 1);
            out.put(URLDecoder.decode(key, StandardCharsets.UTF_8), URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
        return out;
    }

    public static Callback validate(Map<String, String> query, String expectedState) {
        if (!expectedState.equals(query.get("state"))) return new Callback(null, "Login failed: state mismatch");
        String error = query.get("error");
        if (error != null) return new Callback(null, error.equals("access_denied") ? "Login cancelled" : "Login failed: " + error);
        String code = query.get("code");
        if (code == null || code.isEmpty()) return new Callback(null, "Login failed: no code");
        return new Callback(code, null);
    }

    public static Tokens parseTokens(String body, String previousRefresh, long nowMs) {
        JsonObject json = JsonParser.parseString(body).getAsJsonObject();
        String access = json.get("access_token").getAsString();
        JsonElement refresh = json.get("refresh_token");
        String newRefresh = refresh != null && !refresh.isJsonNull() ? refresh.getAsString() : previousRefresh;
        long expiresIn = json.has("expires_in") ? json.get("expires_in").getAsLong() : 3600;
        return new Tokens(access, newRefresh, nowMs + expiresIn * 1000);
    }

    public static Tokens exchange(HttpClient http, String clientId, String code, String verifier) throws IOException, InterruptedException {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "authorization_code");
        form.put("code", code);
        form.put("redirect_uri", REDIRECT_URI);
        form.put("client_id", clientId);
        form.put("code_verifier", verifier);
        return post(http, form, null);
    }

    public static Tokens refresh(HttpClient http, String clientId, String refreshToken) throws IOException, InterruptedException {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "refresh_token");
        form.put("refresh_token", refreshToken);
        form.put("client_id", clientId);
        return post(http, form, refreshToken);
    }

    private static Tokens post(HttpClient http, Map<String, String> form, String previousRefresh) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(TOKEN_URL))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(form)))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new TokenException(response.statusCode());
        try {
            return parseTokens(response.body(), previousRefresh, System.currentTimeMillis());
        } catch (RuntimeException e) {
            // A body Gson cannot read: an outage, not a revoked login.
            throw new TokenException(response.statusCode());
        }
    }

    /**
     * Opens the browser on Spotify's consent page and waits for the callback. {@code done} gets the tokens;
     * {@code failed} gets a message, or null when the login timed out. Both run off the game thread, and neither
     * runs after {@link #cancel()}.
     */
    public synchronized void login(HttpClient http, String clientId, Consumer<Tokens> done, Consumer<String> failed) {
        cancel();
        SecureRandom random = new SecureRandom();
        String verifier = Pkce.verifier(random);
        String state = Pkce.state(random);
        HttpServer created;
        try {
            created = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 0);
        } catch (IOException e) {
            failed.accept("Port " + PORT + " is in use");
            return;
        }
        AtomicBoolean over = new AtomicBoolean();
        ExecutorService pool = Executors.newSingleThreadExecutor(SpotifyAuth::daemon);
        created.setExecutor(pool);
        created.createContext("/callback", exchange -> {
            Callback callback = validate(parseQuery(exchange.getRequestURI().getRawQuery()), state);
            respond(exchange, callback.code() != null);
            if (!over.compareAndSet(false, true)) return;
            stop(created, pool);
            if (callback.code() == null) {
                failed.accept(callback.error());
                return;
            }
            try {
                done.accept(exchange(http, clientId, callback.code(), verifier));
            } catch (IOException | RuntimeException e) {
                failed.accept("Login failed (" + e.getClass().getSimpleName() + ")");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        created.start();
        server = created;
        handlers = pool;
        finished = over;
        CompletableFuture.delayedExecutor(LOGIN_TIMEOUT_MS, TimeUnit.MILLISECONDS).execute(() -> {
            if (!over.compareAndSet(false, true)) return;
            stop(created, pool);
            failed.accept(null);
        });
        Blaze3D.openUri(URI.create(authorizeUrl(clientId, Pkce.challenge(verifier), state)));
    }

    /** Stops a login that is waiting for the browser; its callbacks never run. */
    public synchronized void cancel() {
        if (finished != null && finished.compareAndSet(false, true)) stop(server, handlers);
        server = null;
        handlers = null;
        finished = null;
    }

    private static void stop(HttpServer server, ExecutorService pool) {
        server.stop(0);
        pool.shutdown();
    }

    private static void respond(HttpExchange exchange, boolean ok) throws IOException {
        String text = ok ? "Spotify is connected. You can close this tab." : "Spotify login failed. You can close this tab and try again.";
        byte[] body = ("<!doctype html><meta charset=utf-8><title>Vanita</title>"
                + "<body style=\"font-family:sans-serif;background:#121212;color:#fff;text-align:center;padding-top:20vh\">"
                + "<h2>" + text + "</h2>").getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static Thread daemon(Runnable task) {
        Thread thread = new Thread(task, "Vanita Spotify login");
        thread.setDaemon(true);
        return thread;
    }
}
