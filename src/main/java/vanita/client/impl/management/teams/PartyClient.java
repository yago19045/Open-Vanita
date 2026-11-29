package vanita.client.impl.management.teams;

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
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Handles communication with the Cloudflare Worker Party API for multiplayer party sync,
 * strict password verification, and invite confirmations.
 */
public final class PartyClient {

    private static final String BASE_URL = "https://vanita-license.8ballpoolyaguin.workers.dev";
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();

    public record PartyRoom(
            String name,
            String owner,
            boolean allowCoords,
            boolean hasPassword,
            List<String> members,
            long updatedAt
    ) {}

    public record PartyInvite(
            String roomName,
            String from,
            boolean hasPassword,
            boolean allowCoords,
            long timestamp
    ) {}

    public record PartyResponse(boolean success, String message, PartyRoom room) {}

    public record PollResponse(boolean success, boolean inParty, PartyRoom room, List<PartyInvite> invites) {}

    public static String getSelfNick() {
        if (MC != null && MC.player != null) {
            String nick = MC.player.getName().getString();
            if (nick != null && !nick.isBlank()) return nick.trim();
        }
        if (MC != null && MC.getUser() != null) {
            String name = MC.getUser().getName();
            if (name != null && !name.isBlank()) return name.trim();
        }
        return "Player";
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

    private static HttpRequest.Builder postJson(String endpoint, JsonObject body) {
        String token = readToken();
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + endpoint))
                .header("Content-Type", "application/json")
                .header("User-Agent", "Vanita-Client")
                .timeout(Duration.ofSeconds(8))
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
        if (token != null && !token.isBlank()) {
            builder.header("Authorization", "Bearer " + token);
        }
        return builder;
    }

    public static CompletableFuture<PartyResponse> createRoom(String name, String password, boolean allowCoords) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("name", name);
                body.addProperty("password", password != null ? password : "");
                body.addProperty("allowCoords", allowCoords);
                body.addProperty("author", getSelfNick());

                HttpResponse<String> res = HTTP.send(postJson("/api/party/create", body).build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                return parsePartyResponse(res);
            } catch (Exception e) {
                Log.error("Error creating party room", e);
                return new PartyResponse(false, "Falha na conexão: " + e.getMessage(), null);
            }
        });
    }

    public static CompletableFuture<PartyResponse> joinRoom(String name, String password) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("name", name);
                body.addProperty("password", password != null ? password : "");
                body.addProperty("author", getSelfNick());

                HttpResponse<String> res = HTTP.send(postJson("/api/party/join", body).build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                return parsePartyResponse(res);
            } catch (Exception e) {
                Log.error("Error joining party room", e);
                return new PartyResponse(false, "Falha na conexão: " + e.getMessage(), null);
            }
        });
    }

    public static CompletableFuture<PartyResponse> invitePlayer(String roomName, String target) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("name", roomName);
                body.addProperty("target", target);
                body.addProperty("author", getSelfNick());

                HttpResponse<String> res = HTTP.send(postJson("/api/party/invite", body).build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                return parsePartyResponse(res);
            } catch (Exception e) {
                Log.error("Error inviting player to party", e);
                return new PartyResponse(false, "Falha na conexão: " + e.getMessage(), null);
            }
        });
    }

    public static CompletableFuture<PartyResponse> acceptInvite(String roomName) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("name", roomName);
                body.addProperty("author", getSelfNick());

                HttpResponse<String> res = HTTP.send(postJson("/api/party/accept", body).build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                return parsePartyResponse(res);
            } catch (Exception e) {
                Log.error("Error accepting party invite", e);
                return new PartyResponse(false, "Falha na conexão: " + e.getMessage(), null);
            }
        });
    }

    public static CompletableFuture<PartyResponse> declineInvite(String roomName) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("name", roomName);
                body.addProperty("author", getSelfNick());

                HttpResponse<String> res = HTTP.send(postJson("/api/party/decline", body).build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                return parsePartyResponse(res);
            } catch (Exception e) {
                return new PartyResponse(false, "Falha na conexão", null);
            }
        });
    }

    public static CompletableFuture<PartyResponse> leaveRoom() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("author", getSelfNick());

                HttpResponse<String> res = HTTP.send(postJson("/api/party/leave", body).build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                return parsePartyResponse(res);
            } catch (Exception e) {
                return new PartyResponse(false, "Falha na conexão", null);
            }
        });
    }

    public static CompletableFuture<PartyResponse> kickPlayer(String roomName, String target) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("name", roomName);
                body.addProperty("target", target);
                body.addProperty("author", getSelfNick());

                HttpResponse<String> res = HTTP.send(postJson("/api/party/kick", body).build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                return parsePartyResponse(res);
            } catch (Exception e) {
                return new PartyResponse(false, "Falha na conexão: " + e.getMessage(), null);
            }
        });
    }

    public static CompletableFuture<PollResponse> poll() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String player = getSelfNick();
                String uri = BASE_URL + "/api/party/poll?player=" + player;
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(uri))
                        .header("User-Agent", "Vanita-Client")
                        .timeout(Duration.ofSeconds(6))
                        .GET()
                        .build();

                HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (res.statusCode() != 200) {
                    return new PollResponse(false, false, null, List.of());
                }

                JsonObject obj = JsonParser.parseString(res.body()).getAsJsonObject();
                boolean success = obj.has("success") && obj.get("success").getAsBoolean();
                boolean inParty = obj.has("inParty") && obj.get("inParty").getAsBoolean();
                PartyRoom room = null;
                if (inParty && obj.has("room") && obj.get("room").isJsonObject()) {
                    room = parseRoom(obj.getAsJsonObject("room"));
                }

                List<PartyInvite> invites = new ArrayList<>();
                if (obj.has("invites") && obj.get("invites").isJsonArray()) {
                    for (JsonElement el : obj.getAsJsonArray("invites")) {
                        if (!el.isJsonObject()) continue;
                        JsonObject invObj = el.getAsJsonObject();
                        invites.add(new PartyInvite(
                                getString(invObj, "roomName", ""),
                                getString(invObj, "from", ""),
                                getBool(invObj, "hasPassword", false),
                                getBool(invObj, "allowCoords", false),
                                getLong(invObj, "timestamp", 0)
                        ));
                    }
                }

                return new PollResponse(success, inParty, room, invites);
            } catch (Exception e) {
                return new PollResponse(false, false, null, List.of());
            }
        });
    }

    private static PartyResponse parsePartyResponse(HttpResponse<String> res) {
        try {
            JsonObject obj = JsonParser.parseString(res.body()).getAsJsonObject();
            boolean ok = res.statusCode() == 200 && obj.has("success") && obj.get("success").getAsBoolean();
            String msg = getString(obj, "message", ok ? "Sucesso!" : "Erro desconhecido");
            PartyRoom room = null;
            if (obj.has("room") && obj.get("room").isJsonObject()) {
                room = parseRoom(obj.getAsJsonObject("room"));
            }
            return new PartyResponse(ok, msg, room);
        } catch (Exception e) {
            return new PartyResponse(res.statusCode() == 200, "HTTP " + res.statusCode(), null);
        }
    }

    private static PartyRoom parseRoom(JsonObject obj) {
        List<String> members = new ArrayList<>();
        if (obj.has("members") && obj.get("members").isJsonArray()) {
            for (JsonElement el : obj.getAsJsonArray("members")) {
                members.add(el.getAsString());
            }
        }
        return new PartyRoom(
                getString(obj, "name", "Room"),
                getString(obj, "owner", "Unknown"),
                getBool(obj, "allowCoords", false),
                getBool(obj, "hasPassword", false),
                members,
                getLong(obj, "updatedAt", 0)
        );
    }

    private static String getString(JsonObject obj, String key, String def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : def;
    }

    private static boolean getBool(JsonObject obj, String key, boolean def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsBoolean() : def;
    }

    private static long getLong(JsonObject obj, String key, long def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsLong() : def;
    }
}
