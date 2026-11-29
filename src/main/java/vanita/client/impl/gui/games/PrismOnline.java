package vanita.client.impl.gui.games;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * Prism Drop against another Vanita player: each plays their own well, dealt the same pieces from the host's seed.
 * Clearing full rows sends the other grey rows; whoever's well fills up first loses. Game thread only.
 * <p>
 * Data sent: {@code {seed}} by the host at the start (and to {@code {ask: true}}), then after every landing
 * {@code {well: [16 row masks], garbage?: n, lost?: true}}.
 * <p>
 * The hub keeps no game data for an away player, and after a drop only the side coming back sends its sync. So the
 * seed is never waited for in silence: a guest without it asks in its sync, and the host's sync carries it. The answer
 * to an ask is the seed, never another ask.
 */
public final class PrismOnline extends OnlineMatch {
    /** Soft drop stays on this long after the key was last seen held. */
    static final long SOFT_MS = 100;
    static final float SOFT_DROP = 8;
    static final float MAX_DT = 0.1f;
    /** Landings go out at most this often (20 a second, under the hub's 30), the well merged and the garbage summed. */
    static final long SEND_MS = 50;

    private int seed;
    /** This side's well; null on the guest until the seed comes. */
    private PrismLogic prism;
    private final int[] theirWell = new int[PrismLogic.H];
    /** Garbage that came before the seed, put in the well when it is made. */
    private int garbageEarly;
    private int pieces;
    private float sinceStep;
    private long last = -1;
    private long softUntil;
    /** The last tick was held: time stands, and so does the piece. */
    private boolean held;
    private boolean theyLost;
    private long lastSent = Long.MIN_VALUE / 2;
    /** A landing not sent yet, held back by {@link #SEND_MS}. */
    private boolean unsent;
    /** Garbage owed to the opponent and not sent yet: never dropped, at most a well's worth per message. */
    private int garbageOwed;

    public PrismOnline(String id, String opponent, boolean host, int seed) {
        super(id, opponent, host);
        this.seed = seed;
        if (host) prism = new PrismLogic(seed);
    }

    /** The match being played when it is Prism Drop, or null. */
    public static PrismOnline current() {
        return OnlineMatch.current() instanceof PrismOnline match ? match : null;
    }

    @Override
    public String game() {
        return "prism";
    }

    public PrismLogic prism() {
        return prism;
    }

    /** The opponent's well as they last sent it, one bit mask per row. */
    public int[] theirWell() {
        return theirWell.clone();
    }

    /** The drop key is held: the piece falls faster for a moment. */
    public void soft(long now) {
        softUntil = now + SOFT_MS;
    }

    /** Drops the piece; its landing goes out on the next tick. Not while time is held. */
    public void drop() {
        if (prism == null || held || ending() != Ending.NONE) return;
        prism.drop();
        sinceStep = 0;
    }

    @Override
    public JsonObject opening() {
        if (!host()) return null;
        JsonObject data = new JsonObject();
        data.addProperty("seed", seed);
        return data;
    }

    /** Without the seed, a request for it; else the well (and the host's seed, for a guest that missed it). */
    @Override
    public JsonObject sync(long now) {
        if (prism == null) {
            JsonObject ask = new JsonObject();
            ask.addProperty("ask", true);
            return ask;
        }
        JsonObject data = host() ? opening() : new JsonObject();
        data.add("well", well());
        return data;
    }

    @Override
    public Reply tick(long now, boolean held) {
        float dt = last < 0 ? 0 : Math.min(MAX_DT, (now - last) / 1000f);
        last = now;
        this.held = held;
        if (ending() != Ending.NONE || prism == null || held) return IGNORED;
        float interval = prism.interval() / (now < softUntil ? SOFT_DROP : 1);
        sinceStep += dt;
        while (sinceStep >= interval && !prism.over()) {
            sinceStep -= interval;
            prism.step();
        }
        return landed(now);
    }

    /**
     * After pieces land: the well, the garbage they send and the loss, in one message. Held key repeat can land a piece
     * every frame, so a landing within {@link #SEND_MS} of the last message waits and goes out with the next: the
     * latest well, the garbage summed. A loss always goes out at once.
     */
    private Reply landed(long now) {
        if (prism.pieces() != pieces) {
            pieces = prism.pieces();
            unsent = true;
            garbageOwed = (int) Math.min(Integer.MAX_VALUE, (long) garbageOwed + prism.takeGarbage());
        }
        if (!unsent || (!prism.over() && now - lastSent < SEND_MS)) return IGNORED;
        lastSent = now;
        JsonObject data = new JsonObject();
        data.add("well", well());
        int garbage = Math.min(PrismLogic.H, garbageOwed);
        garbageOwed -= garbage;
        // more than a well's worth: the rest goes in the next message
        unsent = garbageOwed > 0;
        if (garbage > 0) data.addProperty("garbage", garbage);
        if (prism.over()) {
            data.addProperty("lost", true);
            end(Ending.GAME, now);
            return new Reply(Kind.ENDED, data);
        }
        return new Reply(Kind.MOVED, data);
    }

    private JsonArray well() {
        JsonArray rows = new JsonArray();
        for (int mask : prism.rowMasks()) rows.add(mask);
        return rows;
    }

    @Override
    public Reply receive(JsonObject data, long now) {
        if (ending() != Ending.NONE) return IGNORED;
        try {
            JsonObject answer = null;
            // the answer to an ask is the seed, never an ask: two waiting sides cannot keep asking each other
            if (data.has("ask") && flag(data.get("ask")) && host()) answer = opening();
            if (data.has("seed")) {
                int sent = whole(data.get("seed"), Integer.MIN_VALUE, Integer.MAX_VALUE);
                // only the host deals, and the seed never changes
                if (host() || (prism != null && sent != seed)) throw new IllegalArgumentException("seed");
                if (prism == null) {
                    seed = sent;
                    prism = new PrismLogic(seed);
                    if (garbageEarly > 0) prism.queueGarbage(garbageEarly);
                    garbageEarly = 0;
                }
            }
            if (data.has("well")) {
                JsonArray rows = data.getAsJsonArray("well");
                if (rows.size() != PrismLogic.H) throw new IllegalArgumentException("well");
                int[] next = new int[PrismLogic.H];
                for (int y = 0; y < PrismLogic.H; y++) next[y] = whole(rows.get(y), 0, (1 << PrismLogic.W) - 1);
                System.arraycopy(next, 0, theirWell, 0, PrismLogic.H);
            }
            if (data.has("garbage")) {
                int rows = whole(data.get("garbage"), 1, PrismLogic.H);
                if (prism != null) prism.queueGarbage(rows);
                else garbageEarly = Math.min(PrismLogic.H, garbageEarly + rows);
            }
            if (data.has("lost") && flag(data.get("lost"))) {
                theyLost = true;
                end(Ending.GAME, now);
                return new Reply(Kind.ENDED, null);
            }
            return new Reply(Kind.IGNORED, answer);
        } catch (RuntimeException e) {
            return desync(now);
        }
    }

    private boolean iLost() {
        return prism != null && prism.over();
    }

    /** This side's loss, told again when it may not have gone out. */
    @Override
    protected JsonObject gameEndingNotice(long now) {
        if (ending() != Ending.GAME || !iLost()) return null;
        JsonObject data = new JsonObject();
        data.add("well", well());
        data.addProperty("lost", true);
        return data;
    }

    @Override
    protected Boolean gameWon() {
        if (iLost()) return false;
        return theyLost ? Boolean.TRUE : null;
    }

    @Override
    protected String gameReason() {
        return iLost() ? "Your well filled up" : "Their well filled up";
    }
}
