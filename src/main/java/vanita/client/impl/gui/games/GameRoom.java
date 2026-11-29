package vanita.client.impl.gui.games;

import com.google.gson.JsonObject;
import vanita.client.impl.irc.IrcClient;
import vanita.client.impl.irc.IrcProtocol;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Multiplayer room/lobby for minigames (Poker, Blackjack, Domino, Uno, Truco).
 * Can be played with 2 or more players over IRC or with local bots.
 */
public final class GameRoom {

    public record RoomPlayer(String name, boolean bot, boolean host) {}

    private static GameRoom current;
    private static final Random RNG = new Random();

    private final String code;
    private final String gameType;
    private final int maxPlayers;
    private final boolean isHost;
    private final List<RoomPlayer> players = new ArrayList<>();
    private boolean started;

    public GameRoom(String code, String gameType, int maxPlayers, boolean isHost, String hostName) {
        this.code = code;
        this.gameType = gameType;
        this.maxPlayers = maxPlayers;
        this.isHost = isHost;
        players.add(new RoomPlayer(hostName, false, true));
    }

    public static GameRoom current() {
        return current;
    }

    public static void setCurrent(GameRoom room) {
        current = room;
    }

    public static String generateCode() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder(4);
        for (int i = 0; i < 4; i++) sb.append(chars.charAt(RNG.nextInt(chars.length())));
        return sb.toString();
    }

    public String code() { return code; }
    public String gameType() { return gameType; }
    public int maxPlayers() { return maxPlayers; }
    public boolean isHost() { return isHost; }
    public boolean started() { return started; }
    public List<RoomPlayer> players() { return players; }

    public void addPlayer(String name, boolean bot) {
        if (players.size() < maxPlayers) {
            players.add(new RoomPlayer(name, bot, false));
        }
    }

    public void removePlayer(String name) {
        players.removeIf(p -> p.name().equalsIgnoreCase(name));
    }

    public void addBot() {
        if (players.size() >= maxPlayers) return;
        String[] botNames = {"Alex", "Steve", "Luna", "Kai", "Nova", "Shadow"};
        String chosen = "Bot_" + (players.size());
        for (String b : botNames) {
            boolean exists = false;
            for (RoomPlayer p : players) {
                if (p.name().equalsIgnoreCase(b)) { exists = true; break; }
            }
            if (!exists) { chosen = b; break; }
        }
        addPlayer(chosen, true);
    }

    public void start() {
        started = true;
    }

    public void broadcast(JsonObject data) {
        if (IrcClient.INSTANCE != null && IrcClient.INSTANCE.connected()) {
            JsonObject msg = new JsonObject();
            msg.addProperty("room", code);
            msg.add("data", data);
            IrcClient.INSTANCE.send(IrcProtocol.game(code, msg));
        }
    }
}
