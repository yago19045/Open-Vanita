package vanita.client.impl.gui.games;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import vanita.client.impl.gui.games.PoolLogic.Group;

import java.util.Random;

/**
 * Eight-ball against another Vanita player. The host is player 0 and breaks. Both sides roll every shot through
 * {@link PoolLogic} in the same fixed steps, so both tables move alike; when the balls stop, the shooter sends the
 * table and keeps it too, and the other side puts its table to match. Game thread only.
 * <p>
 * Data sent: {@code {shot: {angle, power, spin?}, n}}, {@code {place: {x, y}, n}} for ball in hand, the table
 * {@code {balls: [[x, y, 0|1] × 16], n, turn, inHand, groups: [g0, g1], over, winner}} (the host's first one is the
 * rack) and {@code {ask: true}} for it. {@code n}: how many shots have finished.
 */
public final class PoolOnline extends OnlineMatch {
    /** How far off the cloth a ball's spot may be (in a pocket) and still be believed. */
    static final float SLACK = 10;
    /** A table that came during this side's roll is put down at the latest after this long. */
    static final long SNAP_WAIT_MS = 3000;
    static final float MAX_DT = 0.1f;
    static final int MAX_SHOTS = 100_000;

    /** A table as sent: every ball at rest, whose turn, the groups and the result. */
    record Table(int n, float[] xs, float[] ys, boolean[] down, int turn, boolean inHand, Group g0, Group g1,
                 boolean over, int winner) {}

    private final PoolLogic pool;
    /** This side's player number: 0 for the host, 1 for the guest. */
    private final int me;
    /** Has the rack: the host from the start, the guest once the first table comes. */
    private boolean ready;
    private int shots;
    /** This side's own shot is rolling; its table goes out when it stops. */
    private boolean shooting;
    /** The opponent's shot is rolling here; their table is to come. */
    private boolean awaiting;
    /** Their table, come before this side's roll stopped. */
    private Table pending;
    private long pendingAt;
    private float stepping;
    private long last = -1;
    private float impact;
    private float cushion;

    public PoolOnline(String id, String opponent, boolean host) {
        this(id, opponent, host, new Random());
    }

    PoolOnline(String id, String opponent, boolean host, Random random) {
        super(id, opponent, host);
        pool = new PoolLogic(random);
        me = host ? 0 : 1;
        ready = host;
        // the host keeps the rounded rack it sends, as the guest does
        if (host) restore(parse(write(pool, 0)));
    }

    /** The match being played when it is pool, or null. */
    public static PoolOnline current() {
        return OnlineMatch.current() instanceof PoolOnline match ? match : null;
    }

    @Override
    public String game() {
        return "pool";
    }

    PoolLogic pool() {
        return pool;
    }

    public int me() {
        return me;
    }

    public boolean ready() {
        return ready;
    }

    /** Waiting for the opponent's table, or holding it until this side's roll stops. */
    boolean awaiting() {
        return awaiting || pending != null;
    }

    int shots() {
        return shots;
    }

    public boolean myTurn() {
        return ready && ending() == Ending.NONE && !shooting && !awaiting && pending == null
                && !pool.moving() && !pool.over() && pool.turn() == me;
    }

    /** This side's shot; the data to send, or null when it is not this side's turn. */
    public JsonObject shoot(float angle, float power) {
        if (!myTurn()) return null;
        float a = wire(angle);
        float p = wire(Math.max(0, Math.min(1, power)));
        pool.shoot(a, p);
        shooting = true;
        stepping = 0;
        JsonObject shot = new JsonObject();
        shot.addProperty("angle", a);
        shot.addProperty("power", p);
        JsonObject data = new JsonObject();
        data.add("shot", shot);
        data.addProperty("n", shots);
        return data;
    }

    /** Puts the cue ball down with ball in hand; the data to send, or null when it may not go there. */
    public JsonObject place(float x, float y) {
        if (!myTurn() || !pool.inHand()) return null;
        float px = wire(x);
        float py = wire(y);
        if (!pool.place(px, py)) return null;
        JsonObject at = new JsonObject();
        at.addProperty("x", px);
        at.addProperty("y", py);
        JsonObject data = new JsonObject();
        data.add("place", at);
        data.addProperty("n", shots);
        return data;
    }

    /** The host's rack, as the first table. */
    @Override
    public JsonObject opening() {
        return host() ? write(pool, shots) : null;
    }

    /**
     * Without the rack, or waiting for a table that has not come (it may have been lost in a drop: the hub keeps no
     * game data for an away player), a request for it; else {@link #state()}.
     */
    @Override
    public JsonObject sync(long now) {
        if (!ready || (awaiting && pending == null)) {
            JsonObject ask = new JsonObject();
            ask.addProperty("ask", true);
            return ask;
        }
        return state();
    }

    /**
     * While a shot rolls, the empty ping (the shooter's table goes out when it stops); else the table. Never a request,
     * so two sides that both wait cannot keep asking each other.
     */
    private JsonObject state() {
        if (shooting || awaiting || pending != null || pool.moving()) return new JsonObject();
        return write(pool, shots);
    }

    @Override
    public Reply tick(long now, boolean held) {
        float dt = last < 0 ? 0 : Math.min(MAX_DT, (now - last) / 1000f);
        last = now;
        if (ending() != Ending.NONE) return IGNORED;
        if (pending != null && (!pool.moving() || now - pendingAt >= SNAP_WAIT_MS)) return apply(pending, now);
        if (!pool.moving()) return IGNORED;
        // Fixed steps, the same on both sides, so a shot rolls the same on both tables.
        stepping += dt;
        while (stepping >= PoolLogic.STEP && pool.moving()) {
            stepping -= PoolLogic.STEP;
            pool.update(PoolLogic.STEP);
            impact = Math.max(impact, pool.impact());
            cushion = Math.max(cushion, pool.cushion());
        }
        if (!shooting || pool.moving()) return IGNORED;
        shooting = false;
        shots++;
        JsonObject table = write(pool, shots);
        // this side keeps the rounded numbers it sends
        restore(parse(table));
        if (pool.over()) {
            end(Ending.GAME, now);
            return new Reply(Kind.ENDED, table);
        }
        return new Reply(Kind.MOVED, table);
    }

    @Override
    public Reply receive(JsonObject data, long now) {
        if (ending() != Ending.NONE) return IGNORED;
        try {
            if (data.has("ask")) return new Reply(Kind.IGNORED, ready ? state() : null);
            if (data.has("balls")) return table(parse(data), now);
            if (data.has("shot")) return shot(data, now);
            if (data.has("place")) return place(data, now);
            return IGNORED;
        } catch (RuntimeException e) {
            return desync(now);
        }
    }

    private Reply table(Table t, long now) {
        // this side's own shot is rolling: its own table is the one that counts
        if (shooting) return IGNORED;
        // an older table: theirs is behind, so they get this side's
        if (t.n() < shots) return new Reply(Kind.IGNORED, state());
        // one from before the shot this side is rolling for them
        if (t.n() == shots && awaiting) return IGNORED;
        // the final table goes down at once, mid-roll too: the shooter's leave follows it, and the hub's end left
        // must find the match already over by the game
        if (t.over()) return apply(t, now);
        if (pool.moving()) {
            // this side's roll of their shot is still going: the table waits for it to stop
            pending = t;
            pendingAt = now;
            return IGNORED;
        }
        return apply(t, now);
    }

    private Reply shot(JsonObject data, long now) {
        int n = whole(data.get("n"), 0, MAX_SHOTS);
        Reply flushed = flush(now);
        if (flushed != null && flushed.kind() == Kind.ENDED) return flushed;
        if (n < shots) return IGNORED;
        if (n > shots || !ready) return new Reply(Kind.IGNORED, sync(now));
        JsonObject shot = data.getAsJsonObject("shot");
        float angle = number(shot.get("angle"), -7, 7);
        float power = number(shot.get("power"), 0, 1);
        // the table has no spin: one sent is checked, then left out
        if (shot.has("spin")) number(shot.get("spin"), -1, 1);
        if (shooting || awaiting || pool.moving() || pool.over() || pool.turn() == me) return desync(now);
        pool.shoot(angle, power);
        awaiting = true;
        stepping = 0;
        return new Reply(Kind.MOVED, null);
    }

    private Reply place(JsonObject data, long now) {
        int n = whole(data.get("n"), 0, MAX_SHOTS);
        Reply flushed = flush(now);
        if (flushed != null && flushed.kind() == Kind.ENDED) return flushed;
        if (n < shots) return IGNORED;
        if (n > shots || !ready) return new Reply(Kind.IGNORED, sync(now));
        JsonObject at = data.getAsJsonObject("place");
        float x = number(at.get("x"), 0, PoolLogic.W);
        float y = number(at.get("y"), 0, PoolLogic.H);
        if (shooting || awaiting || pool.turn() == me || !pool.place(x, y)) return desync(now);
        return new Reply(Kind.MOVED, null);
    }

    /** A table held during this side's roll is put down before the hub's end closes the match. */
    @Override
    public void settleBeforeHubEnd(long now) {
        if (ending() == Ending.NONE) flush(now);
    }

    /** A table held during this side's roll, put down before anything else happens; null when there is none. */
    private Reply flush(long now) {
        return pending == null ? null : apply(pending, now);
    }

    private Reply apply(Table t, long now) {
        restore(t);
        shots = t.n();
        ready = true;
        awaiting = false;
        pending = null;
        stepping = 0;
        if (pool.over()) {
            end(Ending.GAME, now);
            return new Reply(Kind.ENDED, null);
        }
        return new Reply(Kind.MOVED, null);
    }

    private void restore(Table t) {
        pool.restore(t.xs(), t.ys(), t.down(), t.turn(), t.inHand(), t.g0(), t.g1(), t.over(), t.winner());
    }

    static JsonObject write(PoolLogic pool, int n) {
        JsonArray balls = new JsonArray();
        for (PoolLogic.Ball b : pool.balls()) {
            JsonArray ball = new JsonArray();
            ball.add(wire(b.x));
            ball.add(wire(b.y));
            ball.add(b.pocketed ? 1 : 0);
            balls.add(ball);
        }
        JsonArray groups = new JsonArray();
        groups.add(pool.group(0).ordinal());
        groups.add(pool.group(1).ordinal());
        JsonObject data = new JsonObject();
        data.add("balls", balls);
        data.addProperty("n", n);
        data.addProperty("turn", pool.turn());
        data.addProperty("inHand", pool.inHand());
        data.add("groups", groups);
        data.addProperty("over", pool.over());
        data.addProperty("winner", pool.winner());
        return data;
    }

    /** A table from the wire; anything that cannot be a table throws. */
    static Table parse(JsonObject data) {
        int n = whole(data.get("n"), 0, MAX_SHOTS);
        JsonArray balls = data.getAsJsonArray("balls");
        if (balls.size() != 16) throw new IllegalArgumentException("16 balls");
        float[] xs = new float[16];
        float[] ys = new float[16];
        boolean[] down = new boolean[16];
        for (int i = 0; i < 16; i++) {
            JsonArray ball = balls.get(i).getAsJsonArray();
            if (ball.size() != 3) throw new IllegalArgumentException("ball " + i);
            xs[i] = number(ball.get(0), -SLACK, PoolLogic.W + SLACK);
            ys[i] = number(ball.get(1), -SLACK, PoolLogic.H + SLACK);
            down[i] = whole(ball.get(2), 0, 1) == 1;
        }
        int turn = whole(data.get("turn"), 0, 1);
        boolean inHand = flag(data.get("inHand"));
        JsonArray groups = data.getAsJsonArray("groups");
        if (groups.size() != 2) throw new IllegalArgumentException("groups");
        Group g0 = Group.values()[whole(groups.get(0), 0, 2)];
        Group g1 = Group.values()[whole(groups.get(1), 0, 2)];
        if (g1 != g0.other()) throw new IllegalArgumentException("groups " + g0 + " " + g1);
        boolean over = flag(data.get("over"));
        int winner = whole(data.get("winner"), -1, 1);
        if (over != (winner >= 0)) throw new IllegalArgumentException("winner");
        return new Table(n, xs, ys, down, turn, inHand, g0, g1, over, winner);
    }

    /** The hardest knock between balls since the last call, for the screen's sounds. */
    public float takeImpact() {
        float out = impact;
        impact = 0;
        return out;
    }

    /** The hardest bounce off a cushion since the last call. */
    public float takeCushion() {
        float out = cushion;
        cushion = 0;
        return out;
    }

    /** The final table, told again when it may not have gone out. */
    @Override
    protected JsonObject gameEndingNotice(long now) {
        return ending() == Ending.GAME ? write(pool, shots) : null;
    }

    @Override
    protected Boolean gameWon() {
        return pool.winner() < 0 ? null : pool.winner() == me;
    }

    @Override
    protected String gameReason() {
        return "The 8-ball is down";
    }
}
