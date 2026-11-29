package vanita.client.impl.irc;

import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** The invites this client received and the match it plays, with the hub's 60 s and 30 s deadlines. Game thread only. */
public final class IrcGames {
    public static final long INVITE_MS = 60_000;
    public static final long AWAY_MS = 30_000;

    public record Received(String id, String from, String game, int clock, long at) {}
    public record Match(String id, String game, String opponent, boolean host, int clock) {}
    /** What an {@code end} closed: the match, an invite this client got, or one it sent. */
    public enum Closed { MATCH, RECEIVED, SENT }
    /** A leave that could not go out during a drop, with what to tell the opponent again first (null: nothing). */
    public record UnsentLeave(String id, JsonObject notice) {}

    private final Map<String, Received> invites = new LinkedHashMap<>();
    private Match match;
    private long awaySince = -1;
    private long downSince = -1;
    /** Kept across {@link #clear()}: the match is over here, but the hub still holds it until the leave arrives. */
    private UnsentLeave unsentLeave;

    public void invited(IrcProtocol.Invite invite, long now) {
        invites.put(invite.id(), new Received(invite.id(), invite.from(), invite.game(), invite.clock(), now));
    }

    /** Removes and returns the invite; null when it is unknown or older than 60 s. */
    public Received take(String id, long now) {
        if (id == null) return null;
        String cleanId = id.trim();
        Received received = invites.remove(cleanId);
        if (received == null) {
            for (Map.Entry<String, Received> entry : new java.util.ArrayList<>(invites.entrySet())) {
                if (entry.getKey().equalsIgnoreCase(cleanId)) {
                    received = entry.getValue();
                    invites.remove(entry.getKey());
                    break;
                }
            }
        }
        return received != null && now - received.at() < INVITE_MS ? received : null;
    }

    public void started(IrcProtocol.Start start) {
        match = new Match(start.id(), start.game(), start.opponent(), start.host(), start.clock());
        invites.clear();
        awaySince = -1;
        downSince = -1;
    }

    public Match match() {
        return match;
    }

    public Closed ended(IrcProtocol.End end) {
        if (match != null && match.id().equals(end.id())) {
            clear();
            return Closed.MATCH;
        }
        return invites.remove(end.id()) != null ? Closed.RECEIVED : Closed.SENT;
    }

    public void clear() {
        match = null;
        awaySince = -1;
        downSince = -1;
    }

    public void waiting(IrcProtocol.Wait wait, long now) {
        if (match != null && match.id().equals(wait.id())) awaySince = wait.away() ? now : -1;
    }

    /** Seconds before the absent opponent loses by W.O., or -1 while the opponent is here. */
    public int awaySecondsLeft(long now) {
        if (awaySince < 0) return -1;
        return (int) Math.max(0, (AWAY_MS - (now - awaySince)) / 1000);
    }

    /** Called every tick with whether the IRC is connected. */
    public void connection(boolean up, long now) {
        if (up) downSince = -1;
        else if (downSince < 0) downSince = now;
    }

    /** This client was away as long as the hub waits: the match is lost. */
    public boolean ownTimedOut(long now) {
        return match != null && downSince >= 0 && now - downSince >= AWAY_MS;
    }

    /** The leave of match {@code id} did not go out; {@code notice} is the ended match's {@code endingNotice}, may be null. */
    public void rememberUnsentLeave(String id, JsonObject notice) {
        unsentLeave = new UnsentLeave(id, notice);
    }

    /** The unsent leave of match {@code id}, once; null when none is remembered for it. */
    public UnsentLeave takeUnsentLeave(String id) {
        if (unsentLeave == null || !unsentLeave.id().equals(id)) return null;
        UnsentLeave out = unsentLeave;
        unsentLeave = null;
        return out;
    }

    /** The hub's code for a game named in a command, or null. */
    public static String code(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "xadrez", "chess" -> "chess";
            case "sinuca", "pool" -> "pool";
            case "pong" -> "pong";
            case "prism" -> "prism";
            default -> null;
        };
    }

    /** The name shown for a game code, as on its card. */
    public static String title(String code) {
        return switch (code) {
            case "chess" -> "Chess";
            case "pool" -> "Pool";
            case "pong" -> "Pong";
            case "prism" -> "Prism Drop";
            default -> code;
        };
    }

    /** Why {@code minutes} cannot go with {@code game}, or null: only chess has a clock, of 5 or 10 minutes. */
    public static String clockError(String game, int minutes) {
        if (minutes == 0) return null;
        if (!game.equals("chess")) return "Only xadrez has a clock";
        return minutes == 5 || minutes == 10 ? null : "Clock: 5 or 10 minutes";
    }
}
