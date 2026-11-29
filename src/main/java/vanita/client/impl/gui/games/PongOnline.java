package vanita.client.impl.gui.games;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Ping pong against another Vanita player. The host runs the real game ({@link PongLogic}: its paddle on the left,
 * the guest's on the right, put where the guest says) and sends its state; the guest only sends its paddle, and shows
 * the host's state eased toward, mirrored so each player sees themselves on the left. Game thread only.
 * <p>
 * Data sent by the host: {@code {b: [x, y, vx, vy], p: [hostY, guestY], s: [host, guest], w: serving}} at most every
 * {@value #SEND_MS} ms, then {@code {over: true, winner: 0|1, s}} (0: the host won). By the guest: {@code {y}}, only
 * when its paddle moved, at most every {@value #SEND_MS} ms.
 */
public final class PongOnline extends OnlineMatch {
    static final long SEND_MS = 50;
    static final float MAX_DT = 0.1f;
    /** How quickly what the guest shows catches up with the host's state, per second. */
    static final float EASE = 18;
    static final float STEP = 1 / 120f;
    /** A gap this wide between the ball shown and the host's is jumped, not eased. */
    static final float SNAP = 40;
    static final float MAX_V = 1000;
    /** Effects kept for the screen; older ones go, so a return after a while away does not fire them all at once. */
    static final int MAX_EVENTS = 8;

    /** What a screen draws, from this player's side: they are always on the left. */
    public record View(float ballX, float ballY, float myY, float theirY, int myScore, int theirScore, boolean serving, float speed) {}

    /** The host's game; null on the guest. */
    private final PongLogic pong;
    private final List<PongLogic.Event> events = new ArrayList<>();
    private int steer;
    private long last = -1;
    private long lastSent = Long.MIN_VALUE / 2;
    /** 0 the host won, 1 the guest, -1 not over. */
    private int winner = -1;
    // The guest's picture of the host's game, in the host's frame: what is shown, and where the host says it is.
    private float ballX = PongLogic.W / 2;
    private float ballY = PongLogic.H / 2;
    private float targetX = PongLogic.W / 2;
    private float targetY = PongLogic.H / 2;
    private float vx;
    private float vy;
    private float myY = PongLogic.H / 2;
    private float theirY = PongLogic.H / 2;
    private float theirTarget = PongLogic.H / 2;
    private float sentY = Float.NaN;
    private int hostScore;
    private int guestScore;
    private boolean serving = true;
    private float speed = PongLogic.START_SPEED;

    public PongOnline(String id, String opponent, boolean host) {
        this(id, opponent, host, new Random());
    }

    PongOnline(String id, String opponent, boolean host, Random random) {
        super(id, opponent, host);
        pong = host ? remote(new PongLogic(random)) : null;
    }

    private static PongLogic remote(PongLogic logic) {
        logic.remote(true);
        return logic;
    }

    /** The match being played when it is pong, or null. */
    public static PongOnline current() {
        return OnlineMatch.current() instanceof PongOnline match ? match : null;
    }

    @Override
    public String game() {
        return "pong";
    }

    /** This player's paddle: -1 up, 1 down, 0 still. */
    public void steer(int direction) {
        steer = Integer.signum(direction);
    }

    @Override
    public Reply tick(long now, boolean held) {
        float dt = last < 0 ? 0 : Math.min(MAX_DT, (now - last) / 1000f);
        last = now;
        if (ending() != Ending.NONE || held) return IGNORED;
        return host() ? hostTick(dt, now) : guestTick(dt, now);
    }

    private Reply hostTick(float dt, long now) {
        pong.move(steer);
        // Small steps keep a fast ball from skipping past a paddle on a slow tick.
        while (dt > 0) {
            float step = Math.min(dt, STEP);
            pong.update(step);
            if (pong.event() != PongLogic.Event.NONE) event(pong.event());
            dt -= step;
        }
        if (pong.over()) {
            winner = pong.playerWon() ? 0 : 1;
            end(Ending.GAME, now);
            return new Reply(Kind.ENDED, overData());
        }
        if (now - lastSent < SEND_MS) return IGNORED;
        lastSent = now;
        return new Reply(Kind.MOVED, state());
    }

    private Reply guestTick(float dt, long now) {
        // The guest's own paddle moves here at once; the host only hears where it is.
        myY = PongLogic.clampPaddle(myY + steer * PongLogic.PLAYER_SPEED * dt);
        if (!serving) {
            // The ball goes on along its last velocity, off the walls, until the host says otherwise.
            targetX = Math.max(-PongLogic.BALL, Math.min(PongLogic.W + PongLogic.BALL, targetX + vx * dt));
            targetY += vy * dt;
            float r = PongLogic.BALL / 2;
            if (targetY < r) {
                targetY = r;
                vy = Math.abs(vy);
                event(PongLogic.Event.WALL);
            } else if (targetY > PongLogic.H - r) {
                targetY = PongLogic.H - r;
                vy = -Math.abs(vy);
                event(PongLogic.Event.WALL);
            }
        }
        float k = Math.min(1, EASE * dt);
        ballX += (targetX - ballX) * k;
        ballY += (targetY - ballY) * k;
        theirY += (theirTarget - theirY) * k;
        float y = wire(myY);
        if (y == sentY || now - lastSent < SEND_MS) return IGNORED;
        lastSent = now;
        sentY = y;
        JsonObject data = new JsonObject();
        data.addProperty("y", y);
        return new Reply(Kind.MOVED, data);
    }

    @Override
    public Reply receive(JsonObject data, long now) {
        if (ending() != Ending.NONE) return IGNORED;
        try {
            return host() ? fromGuest(data) : fromHost(data, now);
        } catch (RuntimeException e) {
            return desync(now);
        }
    }

    private Reply fromGuest(JsonObject data) {
        if (data.has("y")) pong.opponentPaddle(number(data.get("y"), 0, PongLogic.H));
        return IGNORED;
    }

    private Reply fromHost(JsonObject data, long now) {
        if (data.has("over")) {
            JsonArray s = data.getAsJsonArray("s");
            int hs = whole(s.get(0), 0, PongLogic.TARGET);
            int gs = whole(s.get(1), 0, PongLogic.TARGET);
            winner = whole(data.get("winner"), 0, 1);
            // the final point, for the screen's flash
            if (gs > guestScore) event(PongLogic.Event.PLAYER_SCORES);
            if (hs > hostScore) event(PongLogic.Event.AI_SCORES);
            hostScore = hs;
            guestScore = gs;
            end(Ending.GAME, now);
            return new Reply(Kind.ENDED, null);
        }
        if (!data.has("b")) return IGNORED;
        JsonArray b = data.getAsJsonArray("b");
        JsonArray p = data.getAsJsonArray("p");
        JsonArray s = data.getAsJsonArray("s");
        if (b.size() != 4 || p.size() != 2 || s.size() != 2) throw new IllegalArgumentException("pong state");
        float x = number(b.get(0), -PongLogic.W, 2 * PongLogic.W);
        float y = number(b.get(1), 0, PongLogic.H);
        float nextVx = number(b.get(2), -MAX_V, MAX_V);
        float nextVy = number(b.get(3), -MAX_V, MAX_V);
        float hostY = number(p.get(0), 0, PongLogic.H);
        number(p.get(1), 0, PongLogic.H);
        int hs = whole(s.get(0), 0, PongLogic.TARGET);
        int gs = whole(s.get(1), 0, PongLogic.TARGET);
        boolean nowServing = flag(data.get("w"));
        boolean scored = hs != hostScore || gs != guestScore;
        if (gs > guestScore) event(PongLogic.Event.PLAYER_SCORES);
        if (hs > hostScore) event(PongLogic.Event.AI_SCORES);
        if (!scored && vx != 0 && Math.signum(nextVx) != Math.signum(vx)) event(PongLogic.Event.PADDLE);
        targetX = x;
        targetY = y;
        vx = nextVx;
        vy = nextVy;
        theirTarget = hostY;
        hostScore = hs;
        guestScore = gs;
        serving = nowServing;
        speed = (float) Math.hypot(vx, vy);
        if (scored || Math.abs(targetX - ballX) > SNAP) {
            ballX = targetX;
            ballY = targetY;
        }
        return new Reply(Kind.MOVED, null);
    }

    /** The host's state, so a returning guest catches up at once; the guest's is the empty ping. */
    @Override
    public JsonObject sync(long now) {
        return host() ? state() : super.sync(now);
    }

    JsonObject state() {
        JsonObject data = new JsonObject();
        data.add("b", floats(pong.ballX(), pong.ballY(), pong.vx(), pong.vy()));
        data.add("p", floats(pong.playerY(), pong.aiY()));
        data.add("s", ints(pong.playerScore(), pong.aiScore()));
        data.addProperty("w", pong.serving());
        return data;
    }

    private JsonObject overData() {
        JsonObject data = new JsonObject();
        data.addProperty("over", true);
        data.addProperty("winner", winner);
        data.add("s", ints(pong.playerScore(), pong.aiScore()));
        return data;
    }

    private static JsonArray floats(float... values) {
        JsonArray array = new JsonArray();
        for (float v : values) array.add(wire(v));
        return array;
    }

    private static JsonArray ints(int... values) {
        JsonArray array = new JsonArray();
        for (int v : values) array.add(v);
        return array;
    }

    private void event(PongLogic.Event event) {
        if (events.size() >= MAX_EVENTS) events.remove(0);
        events.add(event);
    }

    /** What happened since the last call, from this player's side, for the screen's effects. */
    public List<PongLogic.Event> takeEvents() {
        List<PongLogic.Event> out = List.copyOf(events);
        events.clear();
        return out;
    }

    public View view() {
        if (host()) {
            return new View(pong.ballX(), pong.ballY(), pong.playerY(), pong.aiY(), pong.playerScore(), pong.aiScore(),
                    pong.serving(), pong.speed());
        }
        return new View(PongLogic.W - ballX, ballY, myY, theirY, guestScore, hostScore, serving, speed);
    }

    /** The host's final score, told again when it may not have gone out. */
    @Override
    protected JsonObject gameEndingNotice(long now) {
        return host() && ending() == Ending.GAME ? overData() : null;
    }

    @Override
    protected Boolean gameWon() {
        return winner < 0 ? null : (winner == 0) == host();
    }

    @Override
    protected String gameReason() {
        View v = view();
        return "Final score " + v.myScore() + "-" + v.theirScore();
    }

    /** For tests: the host's game. */
    PongLogic pong() {
        return pong;
    }
}
