package vanita.client.impl.irc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The hub's JSON messages (license-server/src/hub): what the client writes and reads. */
public final class IrcProtocol {
    public record IrcUser(String conta, UUID uuid, String nick) {}
    public record ChatLine(String conta, String nick, String text, long time) {}

    public sealed interface Incoming permits Online, History, Join, Update, Part, Chat, Error, Invite, Start, GameData, End, Wait {}
    public record Online(List<IrcUser> users) implements Incoming {}
    public record History(List<ChatLine> messages) implements Incoming {}
    public record Join(IrcUser user) implements Incoming {}
    public record Update(IrcUser user) implements Incoming {}
    public record Part(IrcUser user) implements Incoming {}
    public record Chat(ChatLine line) implements Incoming {}
    public record Error(String code) implements Incoming {}
    public record Invite(String id, String from, String game, int clock) implements Incoming {}
    /** {@code host}: this client invited; {@code resume}: the match goes on after a reconnect. */
    public record Start(String id, String game, String opponent, boolean host, int clock, boolean resume) implements Incoming {}
    public record GameData(String id, JsonObject data) implements Incoming {}
    public record End(String id, String reason) implements Incoming {}
    /** The opponent dropped ({@code away}) or came back. */
    public record Wait(String id, boolean away) implements Incoming {}

    private IrcProtocol() {}

    public static String hello(UUID uuid, String nick) {
        JsonObject json = new JsonObject();
        json.addProperty("t", "hello");
        if (uuid != null) json.addProperty("uuid", uuid.toString());
        json.addProperty("nick", nick);
        return json.toString();
    }

    public static String chat(String text) {
        JsonObject json = new JsonObject();
        json.addProperty("t", "chat");
        json.addProperty("text", text);
        return json.toString();
    }

    public static String invite(String to, String game, int clock) {
        JsonObject json = new JsonObject();
        json.addProperty("t", "invite");
        json.addProperty("to", to);
        json.addProperty("game", game);
        if (clock > 0) json.addProperty("clock", clock);
        return json.toString();
    }

    public static String answer(String id, boolean accept) {
        JsonObject json = new JsonObject();
        json.addProperty("t", "answer");
        json.addProperty("id", id);
        json.addProperty("accept", accept);
        return json.toString();
    }

    public static String game(String id, JsonObject data) {
        JsonObject json = new JsonObject();
        json.addProperty("t", "game");
        json.addProperty("id", id);
        json.add("data", data);
        return json.toString();
    }

    public static String leave(String id) {
        JsonObject json = new JsonObject();
        json.addProperty("t", "leave");
        json.addProperty("id", id);
        return json.toString();
    }

    /** A message from the hub, or null when it is malformed or of a kind this client does not know. */
    public static Incoming read(String raw) {
        try {
            JsonObject json = JsonParser.parseString(raw).getAsJsonObject();
            return switch (json.get("t").getAsString()) {
                case "online" -> new Online(users(json.getAsJsonArray("users")));
                case "history" -> new History(lines(json.getAsJsonArray("messages")));
                case "join" -> new Join(user(json.getAsJsonObject("user")));
                case "update" -> new Update(user(json.getAsJsonObject("user")));
                case "part" -> new Part(user(json.getAsJsonObject("user")));
                case "chat" -> new Chat(line(json));
                case "error" -> new Error(json.get("code").getAsString());
                case "invite" -> new Invite(json.get("id").getAsString(), json.get("from").getAsString(),
                        json.get("game").getAsString(), optInt(json, "clock"));
                case "start" -> new Start(json.get("id").getAsString(), json.get("game").getAsString(),
                        json.get("opponent").getAsString(), json.get("host").getAsBoolean(), optInt(json, "clock"),
                        json.has("resume") && json.get("resume").getAsBoolean());
                case "game" -> new GameData(json.get("id").getAsString(), json.getAsJsonObject("data"));
                case "end" -> new End(json.get("id").getAsString(), json.get("reason").getAsString());
                case "wait" -> new Wait(json.get("id").getAsString(), json.get("away").getAsBoolean());
                default -> null;
            };
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int optInt(JsonObject json, String key) {
        JsonElement value = json.get(key);
        return value == null || value.isJsonNull() ? 0 : value.getAsInt();
    }

    private static List<IrcUser> users(JsonArray array) {
        List<IrcUser> out = new ArrayList<>(array.size());
        for (JsonElement element : array) out.add(user(element.getAsJsonObject()));
        return out;
    }

    private static List<ChatLine> lines(JsonArray array) {
        List<ChatLine> out = new ArrayList<>(array.size());
        for (JsonElement element : array) out.add(line(element.getAsJsonObject()));
        return out;
    }

    private static IrcUser user(JsonObject json) {
        JsonElement uuid = json.get("uuid");
        return new IrcUser(json.get("conta").getAsString(),
                uuid == null || uuid.isJsonNull() ? null : UUID.fromString(uuid.getAsString()),
                json.get("nick").getAsString());
    }

    private static ChatLine line(JsonObject json) {
        return new ChatLine(json.get("conta").getAsString(), json.get("nick").getAsString(),
                json.get("text").getAsString(), json.get("time").getAsLong());
    }
}
