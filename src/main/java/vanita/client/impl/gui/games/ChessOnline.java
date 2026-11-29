package vanita.client.impl.gui.games;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import vanita.client.impl.gui.games.ChessBoard.Move;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A chess match against another Vanita player. Both clients check every move with {@link ChessLogic}; the hub only
 * relays. Game thread only.
 * <p>
 * Data sent: {@code {move: {from, to, promotion?}, n, left?}} for a move ({@code n}: how many moves came before it,
 * {@code left}: the mover's clock), {@code {sync: ["e2e4", ...], left?}} to compare the move lists after a reconnect or a
 * gap, and {@code {flag: true}} when the sender's time ran out.
 */
public final class ChessOnline extends OnlineMatch {
    private static final String PROMOTIONS = "nbrq";
    private static final Pattern UCI = Pattern.compile("[a-h][1-8][a-h][1-8][nbrq]?");

    private final int mySide;
    private final ChessLogic chess = new ChessLogic();
    /** Every move so far in UCI, the list both sides compare. */
    private final List<String> played = new ArrayList<>();
    private final ChessClock clock;

    public ChessOnline(String id, String opponent, boolean white, int clockMinutes, long now) {
        super(id, opponent, white);
        this.mySide = white ? ChessBoard.WHITE : ChessBoard.BLACK;
        this.clock = clockMinutes > 0 ? new ChessClock(clockMinutes * 60_000L, now) : null;
    }

    /** The match being played when it is chess, or null. */
    public static ChessOnline current() {
        return OnlineMatch.current() instanceof ChessOnline match ? match : null;
    }

    @Override
    public String game() {
        return "chess";
    }

    public int mySide() {
        return mySide;
    }

    public ChessLogic chess() {
        return chess;
    }

    /** Null when the match has no clock. */
    public ChessClock clock() {
        return clock;
    }

    public boolean myTurn() {
        return ending() == Ending.NONE && chess.board().side() == mySide;
    }

    /** Plays this client's move; the data to send, or null when it is not legal now. */
    public JsonObject move(Move m, long now) {
        if (!myTurn() || !chess.play(m)) return null;
        played.add(m.toString());
        JsonObject data = new JsonObject();
        data.add("move", encode(m));
        data.addProperty("n", played.size() - 1);
        if (clock != null) {
            clock.switchTo(-mySide, now);
            data.addProperty("left", clock.left(mySide, now));
        }
        settle(now);
        return data;
    }

    @Override
    public Reply receive(JsonObject data, long now) {
        if (ending() != Ending.NONE) return IGNORED;
        try {
            if (data.has("flag")) {
                // only the side to move can run out of time
                if (clock == null || chess.board().side() == mySide) return IGNORED;
                end(Ending.WON_ON_TIME, now);
                return new Reply(Kind.ENDED, null);
            }
            if (data.has("sync")) return compare(data, now);
            if (!data.has("move")) return IGNORED;
            int n = data.get("n").getAsInt();
            if (n < played.size()) return IGNORED; // already played
            Move m = decode(data.getAsJsonObject("move"));
            if (n > played.size() || m == null || chess.board().side() == mySide || !chess.play(m)) {
                // a gap or a move that does not fit: compare the lists
                return new Reply(Kind.IGNORED, sync(now));
            }
            played.add(m.toString());
            opponentMoved(data, now);
            settle(now);
            return new Reply(ending() == Ending.NONE ? Kind.MOVED : Kind.ENDED, null);
        } catch (RuntimeException e) {
            return IGNORED;
        }
    }

    private Reply compare(JsonObject data, long now) {
        JsonArray theirs = data.getAsJsonArray("sync");
        int common = Math.min(theirs.size(), played.size());
        for (int i = 0; i < common; i++) {
            if (!theirs.get(i).getAsString().equals(played.get(i))) return desync(now);
        }
        if (theirs.size() < played.size()) return new Reply(Kind.IGNORED, sync(now));
        if (theirs.size() == played.size()) return IGNORED;
        for (int i = played.size(); i < theirs.size(); i++) {
            Move m = parse(theirs.get(i).getAsString());
            if (m == null || !chess.play(m)) return desync(now);
            played.add(m.toString());
        }
        opponentMoved(data, now);
        settle(now);
        return new Reply(ending() == Ending.NONE ? Kind.MOVED : Kind.ENDED, null);
    }

    /** After the opponent's moves: the side to move runs, and the opponent's clock is what it said. */
    private void opponentMoved(JsonObject data, long now) {
        if (clock == null) return;
        clock.switchTo(chess.board().side(), now);
        if (data.has("left")) clock.set(-mySide, data.get("left").getAsLong(), now);
    }

    /** This client's move list, for the opponent to compare. */
    @Override
    public JsonObject sync(long now) {
        JsonArray list = new JsonArray();
        played.forEach(list::add);
        JsonObject data = new JsonObject();
        data.add("sync", list);
        if (clock != null) data.addProperty("left", clock.left(mySide, now));
        return data;
    }

    /** The clock running out on this client's turn. */
    @Override
    public Reply tick(long now, boolean held) {
        JsonObject flag = flagIfOut(now);
        return flag == null ? IGNORED : new Reply(Kind.ENDED, flag);
    }

    /** Once this client's time runs out on its turn: the data to tell the opponent, or null. */
    public JsonObject flagIfOut(long now) {
        if (clock == null || !myTurn() || clock.left(mySide, now) > 0) return null;
        end(Ending.LOST_ON_TIME, now);
        JsonObject data = new JsonObject();
        data.addProperty("flag", true);
        return data;
    }

    /**
     * What an ended match must tell the opponent again when it may not have gone out: the lost flag, the move list
     * when the board ended it (so a mate played during a drop reaches them), or null.
     */
    @Override
    protected JsonObject gameEndingNotice(long now) {
        if (ending() == Ending.GAME) return sync(now);
        if (ending() != Ending.LOST_ON_TIME) return null;
        JsonObject data = new JsonObject();
        data.addProperty("flag", true);
        return data;
    }

    @Override
    protected void stopped(long now) {
        if (clock != null) clock.stop(now);
    }

    private void settle(long now) {
        if (chess.over()) end(Ending.GAME, now);
    }

    @Override
    protected Boolean gameWon() {
        return switch (chess.result()) {
            case WHITE_WINS -> mySide == ChessBoard.WHITE;
            case BLACK_WINS -> mySide == ChessBoard.BLACK;
            default -> null;
        };
    }

    @Override
    protected String gameReason() {
        return chess.result().text;
    }

    static JsonObject encode(Move m) {
        JsonObject json = new JsonObject();
        json.addProperty("from", ChessBoard.name(m.from()));
        json.addProperty("to", ChessBoard.name(m.to()));
        if (m.promo() != 0) json.addProperty("promotion", String.valueOf(PROMOTIONS.charAt(m.promo() - ChessBoard.KNIGHT)));
        return json;
    }

    /** The move in {@code json}, or null when its squares or piece are not real. */
    static Move decode(JsonObject json) {
        String from = json.get("from").getAsString();
        String to = json.get("to").getAsString();
        String promotion = json.has("promotion") ? json.get("promotion").getAsString() : "";
        return parse(from + to + promotion);
    }

    /** A move in UCI ({@code e2e4}, {@code e7e8q}), or null. */
    static Move parse(String uci) {
        if (!UCI.matcher(uci).matches()) return null;
        int promo = uci.length() == 5 ? PROMOTIONS.indexOf(uci.charAt(4)) + ChessBoard.KNIGHT : 0;
        return new Move(ChessBoard.square(uci.substring(0, 2)), ChessBoard.square(uci.substring(2, 4)), promo);
    }
}
