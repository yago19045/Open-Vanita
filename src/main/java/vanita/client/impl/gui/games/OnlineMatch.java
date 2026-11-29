package vanita.client.impl.gui.games;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * A match against another Vanita player, kept off the screen so the opponent's data lands while the GUI is closed.
 * The hub only relays {@code game} data between the two; each game says what goes in it, and checks what comes.
 * Game thread only.
 */
public abstract class OnlineMatch {
    public enum Ending {
        NONE(""), GAME(""), WON_ON_TIME("Their time ran out"), LOST_ON_TIME("Your time ran out"),
        OPPONENT_LEFT("Your opponent left"), WALKOVER("Your opponent did not come back"),
        RESIGNED("You left the match"), CONNECTION_LOST("You were away too long"), DESYNC("The boards stopped matching"),
        GONE("The match ended while you were away");

        public final String text;

        Ending(String text) {
            this.text = text;
        }
    }

    public enum Kind { MOVED, IGNORED, ENDED }

    /** {@code answer}: data to send back to the opponent, or null. */
    public record Reply(Kind kind, JsonObject answer) {}

    protected static final Reply IGNORED = new Reply(Kind.IGNORED, null);
    private static OnlineMatch current;

    private final String id;
    private final String opponent;
    private final boolean host;
    private Ending ending = Ending.NONE;

    protected OnlineMatch(String id, String opponent, boolean host) {
        this.id = id;
        this.opponent = opponent;
        this.host = host;
    }

    /** The match being played, of any game, or null. */
    public static OnlineMatch current() {
        return current;
    }

    public static void begin(OnlineMatch match) {
        current = match;
    }

    public static void clear() {
        current = null;
    }

    /** The match for a hub {@code start}, or null for a game this client does not know. */
    public static OnlineMatch create(String game, String id, String opponent, boolean host, int clockMinutes, long now) {
        return switch (game) {
            case "chess" -> new ChessOnline(id, opponent, host, clockMinutes, now);
            case "pong" -> new PongOnline(id, opponent, host);
            case "pool" -> new PoolOnline(id, opponent, host);
            // the guest's seed is never used: it takes the host's
            case "prism" -> new PrismOnline(id, opponent, host, new java.util.Random().nextInt());
            default -> null;
        };
    }

    public final String id() {
        return id;
    }

    public final String opponent() {
        return opponent;
    }

    /** Whether this client sent the challenge: it plays white, breaks, runs the pong ball, picks the seed. */
    public final boolean host() {
        return host;
    }

    public final Ending ending() {
        return ending;
    }

    /** The hub's code for the game: chess, pool, pong or prism. */
    public abstract String game();

    /** The opponent's data. */
    public abstract Reply receive(JsonObject data, long now);

    /** What the host sends as soon as the match starts (the rack, the seed), or null. */
    public JsonObject opening() {
        return null;
    }

    /**
     * What to send after a reconnect so the opponent can compare; at the least an empty object, so a hub that no
     * longer holds the match answers {@code end gone}.
     */
    public JsonObject sync(long now) {
        return new JsonObject();
    }

    /**
     * Time passing, every client tick and every frame of the match's screen. {@code held}: this client is offline or
     * the opponent is away, so a real-time game waits.
     */
    public Reply tick(long now, boolean held) {
        return IGNORED;
    }

    /**
     * What an ended match must tell the opponent again when it may not have gone out, or null. A desync is told the
     * same way in every game ({@link #desyncNotice()}), so the opponent does not take the leave that follows as a win.
     */
    public final JsonObject endingNotice(long now) {
        return ending == Ending.DESYNC ? desyncNotice() : gameEndingNotice(now);
    }

    /** The game's own part of {@link #endingNotice}: an end by its rules or a clock, or null. */
    protected JsonObject gameEndingNotice(long now) {
        return null;
    }

    /**
     * Just before the hub's {@code end} closes a live match: data held back (a pool table waiting for this side's roll
     * to stop) is put down first, so an end by the game's rules is not lost to the hub's {@code left}.
     */
    public void settleBeforeHubEnd(long now) {
    }

    /** What a side that found the boards no longer matching sends before its leave: the same for every game. */
    public static JsonObject desyncNotice() {
        JsonObject data = new JsonObject();
        data.addProperty("desync", true);
        return data;
    }

    /** Whether the opponent's data is {@link #desyncNotice()}: {@code desync} the boolean true, nothing looser. */
    public static boolean isDesyncNotice(JsonObject data) {
        return data != null && data.get("desync") instanceof JsonPrimitive p && p.isBoolean() && p.getAsBoolean();
    }

    /** Ends the match, once. */
    public final void end(Ending how, long now) {
        if (ending != Ending.NONE) return;
        ending = how;
        stopped(now);
    }

    /** After the match ended: a clock stops. */
    protected void stopped(long now) {
    }

    /** For an end by the game's own rules: true won, false lost, null a draw. */
    protected abstract Boolean gameWon();

    /** Why the game's own rules ended it. */
    protected abstract String gameReason();

    /** True when this client won, false when it lost, null for a draw, a desync, an unknown end or a match still going. */
    public final Boolean won() {
        return switch (ending) {
            case NONE, DESYNC, GONE -> null;
            case GAME -> gameWon();
            case WON_ON_TIME, OPPONENT_LEFT, WALKOVER -> true;
            case LOST_ON_TIME, RESIGNED, CONNECTION_LOST -> false;
        };
    }

    public final String reason() {
        return ending == Ending.GAME ? gameReason() : ending.text;
    }

    /** The result's headline, empty while the match goes on. */
    public final String resultTitle() {
        if (ending == Ending.NONE) return "";
        if (ending == Ending.GONE || ending == Ending.DESYNC) return "Match over";
        Boolean won = won();
        return won == null ? "Draw" : won ? "You win!" : "You lose";
    }

    /** Ends it as a desync, for data that does not fit. */
    protected final Reply desync(long now) {
        end(Ending.DESYNC, now);
        return new Reply(Kind.ENDED, null);
    }

    /** How a hub {@code end} of the match closes it here, by its reason. */
    public static Ending fromHub(String reason) {
        return switch (reason) {
            case "timeout" -> Ending.WALKOVER;
            case "lost_timeout" -> Ending.CONNECTION_LOST;
            case "gone" -> Ending.GONE;
            default -> Ending.OPPONENT_LEFT;
        };
    }

    /** The status while the opponent is away, from {@code IRC.awaySecondsLeft}; null when they are not. */
    public static String waitingLine(int seconds) {
        return seconds < 0 ? null : "Waiting for opponent " + seconds + "s";
    }

    /** Two decimals, as floats travel: what is sent is also kept, so both sides hold the very same numbers. */
    public static float wire(float v) {
        return Math.round(v * 100) / 100f;
    }

    /** {@code v}, if it is a real number from {@code lo} to {@code hi}. */
    static float checked(float v, float lo, float hi) {
        if (!Float.isFinite(v) || v < lo || v > hi) throw new IllegalArgumentException("out of range: " + v);
        return v;
    }

    /** A number from the wire, from {@code lo} to {@code hi}; anything else throws. */
    static float number(JsonElement e, float lo, float hi) {
        return checked(numeric(e).floatValue(), lo, hi);
    }

    /** A whole number from the wire, from {@code lo} to {@code hi}; anything else (2.5 too) throws. */
    static int whole(JsonElement e, int lo, int hi) {
        double v = numeric(e).doubleValue();
        if (v != Math.rint(v) || v < lo || v > hi) throw new IllegalArgumentException("out of range: " + v);
        return (int) v;
    }

    /** A true or false from the wire; anything else (a string, a number) throws. */
    static boolean flag(JsonElement e) {
        if (e instanceof JsonPrimitive p && p.isBoolean()) return p.getAsBoolean();
        throw new IllegalArgumentException("not a boolean: " + e);
    }

    /** Only a JSON number: Gson would also read "5" or [5] as one, and those are the wrong type. */
    private static Number numeric(JsonElement e) {
        if (e instanceof JsonPrimitive p && p.isNumber()) return p.getAsNumber();
        throw new IllegalArgumentException("not a number: " + e);
    }
}
