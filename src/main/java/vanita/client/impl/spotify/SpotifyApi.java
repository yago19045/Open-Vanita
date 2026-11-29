package vanita.client.impl.spotify;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import vanita.client.impl.util.log.Log;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;

/** Calls to the Spotify Web API with the user's access token, renewed once after a 401. */
public final class SpotifyApi {

    public static final String BASE = "https://api.spotify.com/v1";

    public enum Outcome {
        OK, NO_CONTENT, UNAUTHORIZED, PREMIUM, NOT_REGISTERED, RESTRICTED, NO_DEVICE, NOT_FOUND, RATE_LIMITED, OFFLINE, FAILED;

        public boolean ok() {
            return this == OK || this == NO_CONTENT;
        }
    }

    public record Response(Outcome outcome, int status, String body, long retryAfterSec) {

        public boolean ok() {
            return outcome.ok();
        }

        /** The body as a JSON object, or null when there is none. */
        public JsonObject json() {
            if (body == null || body.isBlank()) return null;
            try {
                JsonElement element = JsonParser.parseString(body);
                return element.isJsonObject() ? element.getAsJsonObject() : null;
            } catch (RuntimeException e) {
                return null;
            }
        }
    }

    /** Gives the access token; {@code fresh} asks for a new one after a 401. Null: the login is gone. */
    public interface AccessToken {
        String get(boolean fresh) throws IOException, InterruptedException;
    }

    private final HttpClient http;
    private final AccessToken token;

    public SpotifyApi(HttpClient http, AccessToken token) {
        this.http = http;
        this.token = token;
    }

    public static Outcome classify(int status, String body) {
        String text = body == null ? "" : body;
        String lower = text.toLowerCase(Locale.ROOT);
        if (status == 204) return Outcome.NO_CONTENT;
        if (status >= 200 && status < 300) return Outcome.OK;
        if (status == 401) return Outcome.UNAUTHORIZED;
        if (status == 403) {
            if (lower.contains("not registered")) return Outcome.NOT_REGISTERED;
            if (lower.contains("restriction violated")) return Outcome.RESTRICTED;
            return Outcome.PREMIUM;
        }
        if (status == 404) return text.contains("NO_ACTIVE_DEVICE") || lower.contains("no active device") ? Outcome.NO_DEVICE : Outcome.NOT_FOUND;
        if (status == 429) return Outcome.RATE_LIMITED;
        return Outcome.FAILED;
    }

    public static String message(Outcome outcome) {
        return switch (outcome) {
            case OK, NO_CONTENT -> "";
            case UNAUTHORIZED -> "Spotify login expired, connect again";
            case PREMIUM -> "Spotify Premium is required to control playback";
            case NOT_REGISTERED -> "Add your Spotify account under User Management in your app's dashboard";
            case RESTRICTED -> "Spotify does not allow that right now";
            case NO_DEVICE -> "Open Spotify on your PC or phone";
            case NOT_FOUND -> "Spotify does not let apps open that";
            case RATE_LIMITED -> "Spotify asked to slow down, wait a moment";
            case OFFLINE -> "Offline";
            case FAILED -> "Spotify request failed";
        };
    }

    /** {@code method} on {@code BASE + path}; a body is sent as JSON. Network failures become {@code OFFLINE}. */
    public Response call(String method, String path, String jsonBody) throws InterruptedException {
        try {
            String access = token.get(false);
            if (access == null) return new Response(Outcome.UNAUTHORIZED, 401, "", 0);
            HttpResponse<String> response = send(method, path, jsonBody, access);
            if (response.statusCode() == 401) {
                access = token.get(true);
                if (access == null) return new Response(Outcome.UNAUTHORIZED, 401, "", 0);
                response = send(method, path, jsonBody, access);
            }
            String body = response.body() == null ? "" : response.body();
            if (response.statusCode() >= 400) {
                // The path and Spotify's own error text; never the token.
                Log.warn("Spotify {} {} -> {} {}", method, path.split("\\?")[0], response.statusCode(), errorText(body));
            }
            long retryAfter = response.headers().firstValueAsLong("Retry-After").orElse(1);
            return new Response(classify(response.statusCode(), body), response.statusCode(), body, retryAfter);
        } catch (IOException e) {
            Log.warn("Spotify {} {} failed: {}", method, path.split("\\?")[0], e.getClass().getSimpleName());
            return new Response(Outcome.OFFLINE, 0, "", 0);
        }
    }

    /** The "message" and "reason" of a Spotify error body, short. */
    static String errorText(String body) {
        try {
            JsonElement root = JsonParser.parseString(body);
            if (root.isJsonObject() && root.getAsJsonObject().get("error") instanceof JsonObject error) {
                String message = error.has("message") ? error.get("message").getAsString() : "";
                String reason = error.has("reason") ? error.get("reason").getAsString() : "";
                return (message + " " + reason).trim();
            }
        } catch (RuntimeException ignored) {
            // Not JSON: fall through to the raw text.
        }
        return body.length() > 120 ? body.substring(0, 120) : body;
    }

    private HttpResponse<String> send(String method, String path, String jsonBody, String access) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(BASE + path))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + access);
        if (method.equals("GET")) {
            builder.GET();
        } else {
            if (jsonBody != null) builder.header("Content-Type", "application/json");
            builder.method(method, HttpRequest.BodyPublishers.ofString(jsonBody == null ? "" : jsonBody));
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
