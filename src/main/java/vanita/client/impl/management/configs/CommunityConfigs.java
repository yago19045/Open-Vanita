package vanita.client.impl.management.configs;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import vanita.client.EntryPoint;
import vanita.client.impl.util.log.Log;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Handles secure communication with the Cloudflare Worker Community Configs service.
 * Allows browsing, searching, 1-click downloading, and author publishing/updating/deleting.
 */
public final class CommunityConfigs {

    private static final String BASE_URL = "https://vanita-license.8ballpoolyaguin.workers.dev";
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();

    public record CommunityEntry(
            String id,
            String name,
            String author,
            String description,
            String category,
            int downloads,
            long timestamp,
            int size
    ) {}

    public record ResponseStatus(boolean success, String message) {}

    /** Fetches the latest published community configs asynchronously. */
    public static CompletableFuture<List<CommunityEntry>> fetchList() {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/api/configs/list"))
                .header("User-Agent", "Vanita-Client")
                .timeout(Duration.ofSeconds(8))
                .GET()
                .build();

        return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .<List<CommunityEntry>>thenApply(response -> {
                    if (response.statusCode() != 200) {
                        Log.warn("Community configs list failed: HTTP " + response.statusCode());
                        return new ArrayList<CommunityEntry>();
                    }
                    try {
                        JsonArray array = JsonParser.parseString(response.body()).getAsJsonArray();
                        List<CommunityEntry> result = new ArrayList<>();
                        for (JsonElement el : array) {
                            if (!el.isJsonObject()) continue;
                            JsonObject obj = el.getAsJsonObject();
                            result.add(new CommunityEntry(
                                    getString(obj, "id", ""),
                                    getString(obj, "name", "Unnamed"),
                                    getString(obj, "author", "Unknown"),
                                    getString(obj, "description", ""),
                                    getString(obj, "category", "ALL"),
                                    getInt(obj, "downloads", 0),
                                    getLong(obj, "timestamp", 0),
                                    getInt(obj, "size", 0)
                            ));
                        }
                        return result;
                    } catch (Exception e) {
                        Log.error("Failed to parse community configs response", e);
                        return new ArrayList<CommunityEntry>();
                    }
                })
                .exceptionally(ex -> {
                    Log.error("Failed to fetch community configs", ex);
                    return new ArrayList<CommunityEntry>();
                });
    }

    /** Downloads a community config JSON asynchronously by ID. */
    public static CompletableFuture<String> download(String id) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/api/configs/download?id=" + id))
                .header("User-Agent", "Vanita-Client")
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();

        return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(response -> {
                    if (response.statusCode() != 200) {
                        Log.warn("Community config download failed for " + id + ": HTTP " + response.statusCode());
                        return null;
                    }
                    return response.body();
                })
                .exceptionally(ex -> {
                    Log.error("Exception downloading community config " + id, ex);
                    return null;
                });
    }

    /** Publishes a new config to the community repository without a target ID. */
    public static CompletableFuture<ResponseStatus> publish(String name, String description, String category, String rawConfigJson) {
        return publish(null, name, description, category, rawConfigJson);
    }

    /** Publishes or overwrites/updates a config to the community repository. */
    public static CompletableFuture<ResponseStatus> publish(String targetId, String name, String description, String category, String rawConfigJson) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String author = getAuthenticatedUser();
                String token = readToken();

                JsonObject payload = new JsonObject();
                if (targetId != null && !targetId.isBlank()) {
                    payload.addProperty("id", targetId.trim());
                }
                payload.addProperty("name", name.trim());
                payload.addProperty("author", author);
                payload.addProperty("description", description != null ? description.trim() : "");
                payload.addProperty("category", category != null ? category.toUpperCase(Locale.ROOT) : "ALL");

                if (rawConfigJson != null && !rawConfigJson.isBlank()) {
                    JsonObject configObj = JsonParser.parseString(rawConfigJson).getAsJsonObject();
                    JsonObject sanitized = sanitize(configObj);
                    payload.add("config", sanitized);
                }

                String bodyStr = payload.toString();

                HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                        .uri(URI.create(BASE_URL + "/api/configs/publish"))
                        .header("Content-Type", "application/json")
                        .header("User-Agent", "Vanita-Client")
                        .timeout(Duration.ofSeconds(12))
                        .POST(HttpRequest.BodyPublishers.ofString(bodyStr, StandardCharsets.UTF_8));

                if (token != null && !token.isBlank()) {
                    reqBuilder.header("Authorization", "Bearer " + token);
                }

                HttpResponse<String> response = HTTP.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                try {
                    JsonObject resObj = JsonParser.parseString(response.body()).getAsJsonObject();
                    boolean ok = response.statusCode() == 200 && resObj.has("success") && resObj.get("success").getAsBoolean();
                    String msg = getString(resObj, "message", ok ? "Sucesso!" : "Falha na publicação.");
                    return new ResponseStatus(ok, msg);
                } catch (Exception e) {
                    return new ResponseStatus(response.statusCode() == 200, "HTTP " + response.statusCode());
                }
            } catch (Exception e) {
                Log.error("Failed to publish community config", e);
                return new ResponseStatus(false, e.getMessage() != null ? e.getMessage() : "Erro desconhecido");
            }
        });
    }

    /** Deletes an authored community config by ID. */
    public static CompletableFuture<ResponseStatus> delete(String id) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String author = getAuthenticatedUser();
                String token = readToken();

                JsonObject payload = new JsonObject();
                payload.addProperty("id", id);
                payload.addProperty("author", author);

                HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                        .uri(URI.create(BASE_URL + "/api/configs/delete"))
                        .header("Content-Type", "application/json")
                        .header("User-Agent", "Vanita-Client")
                        .timeout(Duration.ofSeconds(10))
                        .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8));

                if (token != null && !token.isBlank()) {
                    reqBuilder.header("Authorization", "Bearer " + token);
                }

                HttpResponse<String> response = HTTP.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                JsonObject resObj = JsonParser.parseString(response.body()).getAsJsonObject();
                boolean ok = response.statusCode() == 200 && resObj.has("success") && resObj.get("success").getAsBoolean();
                String msg = getString(resObj, "message", ok ? "Deletado com sucesso." : "Falha ao deletar.");
                return new ResponseStatus(ok, msg);
            } catch (Exception e) {
                Log.error("Failed to delete community config " + id, e);
                return new ResponseStatus(false, "Erro ao deletar config: " + e.getMessage());
            }
        });
    }

    /** Strips sensitive fields (webhooks, credentials, tokens, IRC keys) before exporting. */
    public static JsonObject sanitize(JsonObject source) {
        JsonObject clean = new JsonObject();
        for (String key : source.keySet()) {
            String lower = key.toLowerCase(Locale.ROOT);
            if (lower.contains("webhook") || lower.contains("irc") || lower.contains("token")
                    || lower.contains("password") || lower.contains("key") || lower.contains("secret")
                    || lower.contains("auth") || lower.contains("credential") || lower.contains("session")) {
                continue; // Omit entirely
            }
            JsonElement el = source.get(key);
            if (el.isJsonObject()) {
                clean.add(key, sanitize(el.getAsJsonObject()));
            } else if (el.isJsonArray()) {
                clean.add(key, el);
            } else {
                clean.add(key, el);
            }
        }
        return clean;
    }

    /** Returns the authenticated user's name if license token exists, or falls back to player/user nick. */
    public static String getAuthenticatedUser() {
        try {
            String token = readToken();
            if (token != null && !token.isBlank()) {
                int dot = token.indexOf('.');
                if (dot > 0) {
                    byte[] jsonBytes = Base64.getUrlDecoder().decode(token.substring(0, dot));
                    JsonObject obj = JsonParser.parseString(new String(jsonBytes, StandardCharsets.UTF_8)).getAsJsonObject();
                    if (obj.has("sub") && !obj.get("sub").isJsonNull()) {
                        String sub = obj.get("sub").getAsString();
                        if (sub != null && !sub.isBlank()) return sub.trim();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return getAuthorNick();
    }

    /** Checks whether an entry is authored by the current player/license. */
    public static boolean isMyConfig(CommunityEntry entry) {
        if (entry == null) return false;
        String myAuth = getAuthenticatedUser().toLowerCase(Locale.ROOT);
        String myNick = getAuthorNick().toLowerCase(Locale.ROOT);
        String entryAuthor = entry.author().toLowerCase(Locale.ROOT);
        return entryAuthor.equals(myAuth) || entryAuthor.equals(myNick);
    }

    /** Returns the client player's in-game nickname. */
    public static String getAuthorNick() {
        if (MC != null && MC.player != null) {
            String nick = MC.player.getName().getString();
            if (nick != null && !nick.isBlank()) return nick;
        }
        if (MC != null && MC.getUser() != null) {
            String name = MC.getUser().getName();
            if (name != null && !name.isBlank()) return name;
        }
        return "VanitaUser";
    }

    private static String readToken() {
        try {
            Path tokenFile = FabricLoader.getInstance().getGameDir().resolve(EntryPoint.MOD_ID).resolve("license.token");
            if (Files.exists(tokenFile)) {
                return Files.readString(tokenFile, StandardCharsets.UTF_8).trim();
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static String getString(JsonObject obj, String key, String def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : def;
    }

    private static int getInt(JsonObject obj, String key, int def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsInt() : def;
    }

    private static long getLong(JsonObject obj, String key, long def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsLong() : def;
    }
}
