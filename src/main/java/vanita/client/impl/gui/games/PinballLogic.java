package vanita.client.impl.gui.games;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * A pinball table {@value #W} wide and {@value #H} tall: pull the plunger back and let go to launch from the lane on
 * the right, keep the ball up with the two flippers, score off the bumpers, slingshots, the three rollovers at the
 * top (all three lit raises the multiplier) and the bank of drop targets (all three down pays a bonus). Three balls;
 * a ball lost right after launch comes back, and big scores earn more.
 */
public final class PinballLogic {

    public static final float W = 120;
    public static final float H = 200;
    public static final float BALL_R = 3;
    public static final int BALLS = 3;

    static final float GRAVITY = 240;
    static final float MAX_SPEED = 420;
    static final float STEP = 1 / 300f;
    static final float WALL_BOUNCE = 0.55f;
    static final float FLIPPER_BOUNCE = 0.3f;
    static final float LAUNCH = 330;
    /** The softest launch, from a quick tap of the plunger; still enough to reach the table. */
    static final float LAUNCH_MIN = 290;
    /** Seconds to pull the plunger all the way back. */
    static final float PULL_TIME = 0.9f;
    /** Seconds of play after a launch during which a drained ball comes back, once per ball. */
    static final float BALL_SAVE = 6;
    static final int EXTRA_BALL = 15000;
    static final int EXTRA_STEP = 30000;
    static final int TARGET_POINTS = 200;
    static final int TARGET_BONUS = 1500;

    public static final float FLIPPER_LEN = 17;
    public static final float FLIPPER_R = 2.5f;
    static final float FLIPPER_SPEED = 20;
    static final float FLIP_ANGLE = (float) Math.toRadians(30);

    /** The plunger lane: right of this, below {@link #LANE_TOP}. */
    public static final float LANE_X = 108;
    static final float LANE_TOP = 60;

    /** What happened during the last {@link #update}, for the screen's sounds and effects. */
    public static final int BUMPER = 1;
    public static final int KICK = 1 << 1;
    public static final int ROLLOVER = 1 << 2;
    public static final int MULTIPLIER = 1 << 3;
    public static final int TARGET = 1 << 4;
    public static final int TARGET_BANK = 1 << 5;
    public static final int DRAINED = 1 << 6;
    public static final int SAVED = 1 << 7;
    public static final int EXTRA = 1 << 8;
    public static final int LAUNCHED = 1 << 9;
    public static final int WALL = 1 << 10;

    public record Wall(float x1, float y1, float x2, float y2, boolean kicks) {
    }

    public record Bumper(float x, float y, float r) {
    }

    public static final List<Wall> WALLS = List.of(
            // Outer edge, with the top corners cut so the launch curls into play.
            new Wall(2, 150, 2, 22, false),
            new Wall(2, 22, 10, 9, false),
            new Wall(10, 9, 25, 2, false),
            new Wall(25, 2, 95, 2, false),
            new Wall(95, 2, 110, 8, false),
            new Wall(110, 8, 118, 20, false),
            new Wall(118, 20, 118, 198, false),
            // The lane: its wall and the plunger the ball rests on.
            new Wall(LANE_X, LANE_TOP, LANE_X, 198, false),
            new Wall(LANE_X, 197, 118, 197, false),
            // Guides down to the flipper pivots.
            new Wall(2, 150, 35, 176, false),
            new Wall(LANE_X, 150, 75, 176, false),
            // Slingshots above the flippers: their inner faces kick.
            new Wall(16, 125, 16, 147, false),
            new Wall(16, 147, 29, 156, false),
            new Wall(16, 125, 29, 156, true),
            new Wall(94, 125, 94, 147, false),
            new Wall(94, 147, 81, 156, false),
            new Wall(94, 125, 81, 156, true));

    public static final List<Bumper> BUMPERS = List.of(new Bumper(40, 52, 7), new Bumper(70, 52, 7), new Bumper(55, 78, 7));

    /** The drop targets, a bank on the right; a hit one drops out of the way until the bank resets. */
    public static final List<Wall> TARGETS = List.of(
            new Wall(78, 100, 84, 100, false), new Wall(86, 100, 92, 100, false), new Wall(94, 100, 100, 100, false));

    /** Rollovers along the top. */
    public static final float[] ROLLOVER_X = {35, 55, 75};
    public static final float ROLLOVER_Y = 18;

    public static final class Flipper {
        public final float px;
        public final float py;
        private final float rest;
        private final float up;
        public float angle;
        float omega;
        boolean pressed;

        Flipper(float px, float py, float rest, float up) {
            this.px = px;
            this.py = py;
            this.rest = rest;
            this.up = up;
            this.angle = rest;
        }

        public float tipX() {
            return px + FLIPPER_LEN * (float) Math.cos(angle);
        }

        public float tipY() {
            return py + FLIPPER_LEN * (float) Math.sin(angle);
        }

        void step(float dt) {
            float target = pressed ? up : rest;
            float delta = target - angle;
            float max = FLIPPER_SPEED * dt;
            float move = Math.max(-max, Math.min(max, delta));
            angle += move;
            omega = move / dt;
        }
    }

    private final Random random;
    public final Flipper left = new Flipper(35, 176, FLIP_ANGLE, -FLIP_ANGLE);
    public final Flipper right = new Flipper(75, 176, (float) Math.PI - FLIP_ANGLE, (float) Math.PI + FLIP_ANGLE);
    private float x;
    private float y;
    private float vx;
    private float vy;
    private int score;
    private int ballsLeft;
    private int multiplier;
    private int nextExtra;
    private final boolean[] lit = new boolean[ROLLOVER_X.length];
    private final boolean[] onRollover = new boolean[ROLLOVER_X.length];
    private final boolean[] dropped = new boolean[TARGETS.size()];
    /** How long each bumper still glows after a hit. */
    private final float[] bumperFlash = new float[BUMPERS.size()];
    private boolean pulling;
    /** How far back the plunger is, 0 to 1. */
    private float plunger;
    /** Seconds of ball save left, and whether this ball has had its save. */
    private float save;
    private boolean saveUsed;
    private int events;
    /** The outward normal of the last segment {@link #bounce} hit. */
    private float normalX;
    private float normalY;

    public PinballLogic(Random random) {
        this.random = random;
        reset();
    }

    public void reset() {
        score = 0;
        ballsLeft = BALLS;
        multiplier = 1;
        nextExtra = EXTRA_BALL;
        Arrays.fill(lit, false);
        Arrays.fill(dropped, false);
        pulling = false;
        saveUsed = false;
        events = 0;
        newBall();
    }

    private void newBall() {
        x = (LANE_X + 118) / 2;
        y = 197 - BALL_R;
        vx = 0;
        vy = 0;
        plunger = 0;
        save = 0;
    }

    public boolean inLane() {
        return x > LANE_X && y > LANE_TOP;
    }

    /** In the lane and still, waiting for the plunger. */
    public boolean resting() {
        return inLane() && Math.abs(vy) <= 1;
    }

    /** Sends a resting ball up the lane at full strength. */
    public void launch() {
        launch(1);
    }

    private void launch(float power) {
        if (over() || !resting()) return;
        vy = -(LAUNCH_MIN + (LAUNCH - LAUNCH_MIN) * power + random.nextFloat() * 25);
        if (!saveUsed) save = BALL_SAVE;
        events |= LAUNCHED;
    }

    /** Whether the plunger is held back; it charges while the ball rests and fires when let go. */
    public void pull(boolean held) {
        pulling = held;
    }

    public void flip(boolean leftDown, boolean rightDown) {
        left.pressed = leftDown;
        right.pressed = rightDown;
    }

    public void update(float dt) {
        events = 0;
        if (over()) return;
        if (pulling && resting()) {
            plunger = Math.min(1, plunger + dt / PULL_TIME);
        } else if (!pulling && plunger > 0) {
            float power = plunger;
            plunger = 0;
            launch(power);
        }
        while (dt > 0 && !over()) {
            float step = Math.min(dt, STEP);
            dt -= step;
            physics(step);
        }
    }

    private void physics(float dt) {
        left.step(dt);
        right.step(dt);
        for (int i = 0; i < bumperFlash.length; i++) bumperFlash[i] = Math.max(0, bumperFlash[i] - dt);
        if (!inLane()) save = Math.max(0, save - dt);
        vy += GRAVITY * dt;
        float speed = (float) Math.hypot(vx, vy);
        if (speed > MAX_SPEED) {
            vx *= MAX_SPEED / speed;
            vy *= MAX_SPEED / speed;
        }
        x += vx * dt;
        y += vy * dt;
        for (Wall wall : WALLS) wall(wall);
        for (int i = 0; i < TARGETS.size(); i++) target(i);
        for (int i = 0; i < BUMPERS.size(); i++) bumper(i);
        flipper(left);
        flipper(right);
        rollovers();
        if (y > H + BALL_R * 2) drain();
    }

    private void drain() {
        if (save > 0) {
            saveUsed = true;
            events |= SAVED;
        } else {
            ballsLeft--;
            saveUsed = false;
            events |= DRAINED;
            if (over()) return;
        }
        newBall();
    }

    /**
     * Pushes the ball out of a segment it overlaps and bounces it off; how fast it was going into the segment, or 0
     * if it was not touching or already moving away. The outward normal is left in {@link #normalX}/{@link #normalY}.
     */
    private float bounce(float x1, float y1, float x2, float y2) {
        float[] hit = closest(x1, y1, x2, y2);
        float dx = x - hit[0];
        float dy = y - hit[1];
        float dist = (float) Math.hypot(dx, dy);
        if (dist >= BALL_R || dist == 0) return 0;
        normalX = dx / dist;
        normalY = dy / dist;
        x = hit[0] + normalX * BALL_R;
        y = hit[1] + normalY * BALL_R;
        float into = vx * normalX + vy * normalY;
        if (into >= 0) return 0;
        vx -= (1 + WALL_BOUNCE) * into * normalX;
        vy -= (1 + WALL_BOUNCE) * into * normalY;
        return -into;
    }

    private void wall(Wall wall) {
        float into = bounce(wall.x1(), wall.y1(), wall.x2(), wall.y2());
        if (wall.kicks() && into > 30) {
            vx += normalX * 160;
            vy += normalY * 160;
            score(10);
            events |= KICK;
        } else if (into > 60) {
            events |= WALL;
        }
    }

    private void target(int i) {
        if (dropped[i]) return;
        Wall t = TARGETS.get(i);
        if (bounce(t.x1(), t.y1(), t.x2(), t.y2()) <= 0) return;
        dropped[i] = true;
        score(TARGET_POINTS);
        events |= TARGET;
        for (boolean down : dropped) if (!down) return;
        Arrays.fill(dropped, false);
        score(TARGET_BONUS);
        events |= TARGET_BANK;
    }

    private void bumper(int i) {
        Bumper b = BUMPERS.get(i);
        float dx = x - b.x();
        float dy = y - b.y();
        float dist = (float) Math.hypot(dx, dy);
        float reach = b.r() + BALL_R;
        if (dist >= reach || dist == 0) return;
        float nx = dx / dist;
        float ny = dy / dist;
        x = b.x() + nx * reach;
        y = b.y() + ny * reach;
        float into = vx * nx + vy * ny;
        if (into >= 0) return;
        // A bumper fires the ball off at a set speed, whatever came in.
        float speed = Math.max(200, (float) Math.hypot(vx, vy));
        float tx = vx - into * nx;
        float ty = vy - into * ny;
        vx = nx * speed * 0.85f + tx * 0.3f;
        vy = ny * speed * 0.85f + ty * 0.3f;
        bumperFlash[i] = 0.15f;
        score(100);
        events |= BUMPER;
    }

    private void flipper(Flipper f) {
        float[] hit = closest(f.px, f.py, f.tipX(), f.tipY());
        float dx = x - hit[0];
        float dy = y - hit[1];
        float dist = (float) Math.hypot(dx, dy);
        float reach = BALL_R + FLIPPER_R;
        if (dist >= reach || dist == 0) return;
        float nx = dx / dist;
        float ny = dy / dist;
        x = hit[0] + nx * reach;
        y = hit[1] + ny * reach;
        // The flipper's own speed where the ball touches it.
        float sx = -f.omega * (hit[1] - f.py);
        float sy = f.omega * (hit[0] - f.px);
        float rx = vx - sx;
        float ry = vy - sy;
        float into = rx * nx + ry * ny;
        if (into >= 0) return;
        rx -= (1 + FLIPPER_BOUNCE) * into * nx;
        ry -= (1 + FLIPPER_BOUNCE) * into * ny;
        vx = rx + sx;
        vy = ry + sy;
    }

    private void rollovers() {
        boolean all = true;
        for (int i = 0; i < ROLLOVER_X.length; i++) {
            boolean on = Math.hypot(x - ROLLOVER_X[i], y - ROLLOVER_Y) < 5;
            if (on && !onRollover[i]) {
                score(50);
                lit[i] = true;
                events |= ROLLOVER;
            }
            onRollover[i] = on;
            all &= lit[i];
        }
        if (all) {
            multiplier++;
            score(500);
            Arrays.fill(lit, false);
            events |= MULTIPLIER;
        }
    }

    private void score(int points) {
        score += points * multiplier;
        if (score >= nextExtra) {
            nextExtra += EXTRA_STEP;
            ballsLeft++;
            events |= EXTRA;
        }
    }

    /** The point of a segment closest to the ball. */
    private float[] closest(float x1, float y1, float x2, float y2) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len2 = dx * dx + dy * dy;
        float t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - x1) * dx + (y - y1) * dy) / len2));
        return new float[]{x1 + dx * t, y1 + dy * t};
    }

    /** For tests: the ball somewhere known. */
    void place(float px, float py, float pvx, float pvy) {
        x = px;
        y = py;
        vx = pvx;
        vy = pvy;
    }

    /** For tests: points as if scored on the table. */
    void award(int points) {
        score(points);
    }

    public float x() {
        return x;
    }

    public float y() {
        return y;
    }

    public float vx() {
        return vx;
    }

    public float vy() {
        return vy;
    }

    public int score() {
        return score;
    }

    public int ballsLeft() {
        return ballsLeft;
    }

    public int multiplier() {
        return multiplier;
    }

    public boolean lit(int i) {
        return lit[i];
    }

    public boolean dropped(int i) {
        return dropped[i];
    }

    public float bumperFlash(int i) {
        return bumperFlash[i];
    }

    public float plunger() {
        return plunger;
    }

    /** Seconds of ball save left; it only counts down once the ball is out of the lane. */
    public float save() {
        return save;
    }

    /** Whether any of the event flags, such as {@link #BUMPER}, came up during the last update. */
    public boolean happened(int event) {
        return (events & event) != 0;
    }

    public boolean over() {
        return ballsLeft <= 0;
    }
}
