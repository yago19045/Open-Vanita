package vanita.client.impl.gui.games;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Eight-ball on a {@value #W}×{@value #H} table, you (player 0) against the computer (player 1). The first ball
 * potted without a foul sets who has solids (1-7) and who stripes (9-15); clear yours, then sink the 8 to win.
 * A foul (scratching, hitting nothing, or hitting the other group first) passes the turn; so does potting none
 * of yours. Sinking the 8 early, or with a foul, loses.
 */
public final class PoolLogic {

    public static final float W = 200;
    public static final float H = 100;
    public static final float R = 2.6f;
    public static final float POCKET_R = 5.5f;
    public static final float MAX_SHOT = 330;
    static final float FRICTION = 60;
    static final float CUSHION = 0.78f;
    static final float RESTITUTION = 0.96f;
    static final float STOP = 2;
    static final float STEP = 1 / 240f;

    public static final float[][] POCKETS = {{0, 0}, {W / 2, -1.5f}, {W, 0}, {0, H}, {W / 2, H + 1.5f}, {W, H}};
    public static final float HEAD_X = W * 0.25f;

    public enum Group {
        NONE, SOLIDS, STRIPES;

        Group other() {
            return this == SOLIDS ? STRIPES : this == STRIPES ? SOLIDS : NONE;
        }
    }

    public static final class Ball {
        public final int number;
        public float x;
        public float y;
        public float vx;
        public float vy;
        public boolean pocketed;

        Ball(int number) {
            this.number = number;
        }

        public Group group() {
            return group(number);
        }

        static Group group(int number) {
            return number >= 1 && number <= 7 ? Group.SOLIDS : number >= 9 ? Group.STRIPES : Group.NONE;
        }
    }

    public record Shot(float angle, float power) {
    }

    private final Random random;
    /** Index 0 is the cue ball, then 1 to 15. */
    private final Ball[] balls = new Ball[16];
    private final Group[] groups = new Group[2];
    private int turn;
    private boolean moving;
    private boolean over;
    private int winner;
    private int firstHit;
    private boolean scratched;
    /** After a foul the next player may put the cue ball anywhere before shooting. */
    private boolean inHand;
    /** The hardest knock between balls, and off a cushion, since the last {@link #update}, for the screen's sounds. */
    private float impact;
    private float cushion;
    private final List<Integer> potted = new ArrayList<>();
    private String message = "";

    public PoolLogic(Random random) {
        this.random = random;
        for (int i = 0; i < balls.length; i++) balls[i] = new Ball(i);
        reset();
    }

    public void reset() {
        groups[0] = Group.NONE;
        groups[1] = Group.NONE;
        turn = 0;
        moving = false;
        over = false;
        inHand = false;
        winner = -1;
        message = "Break!";
        for (Ball b : balls) {
            b.vx = 0;
            b.vy = 0;
            b.pocketed = false;
        }
        balls[0].x = HEAD_X;
        balls[0].y = H / 2;
        // A triangle pointing at the cue ball, the 8 in the middle of the third row.
        List<Integer> rest = new ArrayList<>();
        for (int n = 1; n <= 15; n++) if (n != 8) rest.add(n);
        Collections.shuffle(rest, random);
        float apex = W * 0.7f;
        float dx = R * 2 * 0.8661f + 0.05f;
        int k = 0;
        for (int row = 0; row < 5; row++) {
            for (int i = 0; i <= row; i++) {
                int number = row == 2 && i == 1 ? 8 : rest.get(k++);
                Ball b = balls[number];
                b.x = apex + row * dx;
                b.y = H / 2 + (i - row / 2f) * (R * 2 + 0.05f);
            }
        }
    }

    public void shoot(float angle, float power) {
        if (moving || over) return;
        float speed = Math.max(0, Math.min(1, power)) * MAX_SHOT;
        balls[0].vx = (float) Math.cos(angle) * speed;
        balls[0].vy = (float) Math.sin(angle) * speed;
        moving = true;
        inHand = false;
        firstHit = -1;
        scratched = false;
        potted.clear();
    }

    public void update(float dt) {
        impact = 0;
        cushion = 0;
        if (!moving) return;
        while (dt > 0 && moving) {
            float step = Math.min(dt, STEP);
            dt -= step;
            physics(step);
            if (allStopped()) {
                moving = false;
                endShot();
            }
        }
    }

    private void physics(float dt) {
        for (Ball b : balls) {
            if (b.pocketed) continue;
            float speed = (float) Math.hypot(b.vx, b.vy);
            if (speed > 0) {
                float slowed = Math.max(0, speed - FRICTION * dt);
                if (slowed < STOP && speed < STOP * 2) slowed = 0;
                b.vx *= slowed / speed;
                b.vy *= slowed / speed;
            }
            b.x += b.vx * dt;
            b.y += b.vy * dt;
            if (inPocket(b)) {
                pocket(b);
                continue;
            }
            float intoX = b.x < R || b.x > W - R ? Math.abs(b.vx) : 0;
            float intoY = b.y < R || b.y > H - R ? Math.abs(b.vy) : 0;
            cushion = Math.max(cushion, Math.max(intoX, intoY));
            if (b.x < R) {
                b.x = R;
                b.vx = Math.abs(b.vx) * CUSHION;
            } else if (b.x > W - R) {
                b.x = W - R;
                b.vx = -Math.abs(b.vx) * CUSHION;
            }
            if (b.y < R) {
                b.y = R;
                b.vy = Math.abs(b.vy) * CUSHION;
            } else if (b.y > H - R) {
                b.y = H - R;
                b.vy = -Math.abs(b.vy) * CUSHION;
            }
        }
        for (int i = 0; i < balls.length; i++) {
            Ball a = balls[i];
            if (a.pocketed) continue;
            for (int j = i + 1; j < balls.length; j++) {
                Ball b = balls[j];
                if (b.pocketed) continue;
                collide(a, b);
            }
        }
    }

    private static boolean inPocket(Ball b) {
        for (float[] p : POCKETS) {
            if (Math.hypot(b.x - p[0], b.y - p[1]) < POCKET_R) return true;
        }
        return false;
    }

    private void pocket(Ball b) {
        b.pocketed = true;
        b.vx = 0;
        b.vy = 0;
        if (b.number == 0) scratched = true;
        else potted.add(b.number);
    }

    private void collide(Ball a, Ball b) {
        float dx = b.x - a.x;
        float dy = b.y - a.y;
        float dist = (float) Math.hypot(dx, dy);
        if (dist >= 2 * R || dist == 0) return;
        float nx = dx / dist;
        float ny = dy / dist;
        // Pushed apart so they only touch.
        float overlap = (2 * R - dist) / 2;
        a.x -= nx * overlap;
        a.y -= ny * overlap;
        b.x += nx * overlap;
        b.y += ny * overlap;
        float closing = (a.vx - b.vx) * nx + (a.vy - b.vy) * ny;
        if (closing <= 0) return;
        impact = Math.max(impact, closing);
        if (firstHit < 0) {
            if (a.number == 0) firstHit = b.number;
            else if (b.number == 0) firstHit = a.number;
        }
        // Equal masses: the push along the line of centres is shared out.
        float impulse = closing * (1 + RESTITUTION) / 2;
        a.vx -= impulse * nx;
        a.vy -= impulse * ny;
        b.vx += impulse * nx;
        b.vy += impulse * ny;
    }

    private boolean allStopped() {
        for (Ball b : balls) if (!b.pocketed && (b.vx != 0 || b.vy != 0)) return false;
        return true;
    }

    private void endShot() {
        int player = turn;
        Group mine = groups[player];
        boolean onEight = mine != Group.NONE && remainingBefore(mine) == 0;
        boolean foul = scratched || firstHit < 0
                || (mine == Group.NONE && firstHit == 8)
                || (mine != Group.NONE && Ball.group(firstHit) != mine && !(onEight && firstHit == 8));
        if (potted.contains(8)) {
            over = true;
            winner = !foul && onEight ? player : 1 - player;
            message = winner == 0 ? "You sank the 8!" : "The 8 went down: computer wins";
            return;
        }
        if (scratched) respawnCue();
        inHand = foul;
        if (mine == Group.NONE && !foul && !potted.isEmpty()) {
            groups[player] = Ball.group(potted.get(0));
            groups[1 - player] = groups[player].other();
        }
        boolean pottedOwn = false;
        for (int n : potted) if (groups[player] != Group.NONE && Ball.group(n) == groups[player]) pottedOwn = true;
        if (foul) {
            String why = scratched ? "Scratch" : firstHit < 0 ? "Missed everything" : "Wrong ball first";
            message = why + (player == 0 ? ": computer has ball in hand" : ": ball in hand, place the cue ball");
        }
        else message = pottedOwn ? "Nice, go again" : "";
        if (foul || !pottedOwn) turn = 1 - turn;
    }

    /** How many of {@code group} were left before this shot's pots. */
    private int remainingBefore(Group group) {
        int left = 0;
        for (Ball b : balls) if (b.group() == group && (!b.pocketed || potted.contains(b.number))) left++;
        return left;
    }

    public int remaining(Group group) {
        int left = 0;
        for (Ball b : balls) if (b.group() == group && !b.pocketed) left++;
        return left;
    }

    private void respawnCue() {
        Ball cue = balls[0];
        cue.pocketed = false;
        cue.vx = 0;
        cue.vy = 0;
        cue.y = H / 2;
        for (float x = HEAD_X; x > R; x -= R) {
            cue.x = x;
            if (clear(x, cue.y)) return;
        }
    }

    /** Whether the cue ball may be put down here: on the cloth, clear of the other balls and the pockets. */
    public boolean canPlace(float x, float y) {
        if (x < R || y < R || x > W - R || y > H - R || !clear(x, y)) return false;
        for (float[] p : POCKETS) if (Math.hypot(x - p[0], y - p[1]) < POCKET_R + R) return false;
        return true;
    }

    /** Puts the cue ball down with ball in hand; false, and nothing moves, if it may not go there. */
    public boolean place(float x, float y) {
        if (!inHand || moving || over || !canPlace(x, y)) return false;
        balls[0].x = x;
        balls[0].y = y;
        return true;
    }

    /** The computer's ball in hand: the spot, of a grid over the table, that leaves it the best pot. */
    public void aiPlace() {
        if (!inHand) return;
        Ball cue = balls[0];
        float bestX = cue.x;
        float bestY = cue.y;
        float bestScore = -1;
        for (float x = 10; x < W; x += 8) {
            for (float y = 8; y < H; y += 7) {
                if (!canPlace(x, y)) continue;
                cue.x = x;
                cue.y = y;
                float score = bestPot() == null ? 0 : potScore;
                if (score > bestScore) {
                    bestScore = score;
                    bestX = x;
                    bestY = y;
                }
            }
        }
        cue.x = bestX;
        cue.y = bestY;
    }

    private boolean clear(float x, float y) {
        for (int i = 1; i < balls.length; i++) {
            Ball b = balls[i];
            if (!b.pocketed && Math.hypot(b.x - x, b.y - y) < 2 * R + 0.1f) return false;
        }
        return true;
    }

    /** The balls the player to shoot should hit first. */
    private List<Ball> targets(int player) {
        List<Ball> out = new ArrayList<>();
        Group mine = groups[player];
        for (int i = 1; i < balls.length; i++) {
            Ball b = balls[i];
            if (b.pocketed) continue;
            if (mine == Group.NONE ? b.number != 8 : b.group() == mine) out.add(b);
        }
        if (out.isEmpty() && !balls[8].pocketed) out.add(balls[8]);
        return out;
    }

    /**
     * The computer's shot: the clearest pot it can see (aiming the cue ball where it must meet the target to send
     * it at a pocket), a little off, or a plain hit on its nearest ball when there is no pot.
     */
    public Shot aiShot() {
        Ball cue = balls[0];
        Shot best = bestPot();
        if (best == null) {
            Ball near = null;
            for (Ball t : targets(turn)) {
                if (near == null || Math.hypot(t.x - cue.x, t.y - cue.y) < Math.hypot(near.x - cue.x, near.y - cue.y)) near = t;
            }
            if (near == null) return new Shot(0, 0.4f);
            best = new Shot((float) Math.atan2(near.y - cue.y, near.x - cue.x), 0.55f);
        }
        float wobble = (random.nextFloat() * 2 - 1) * 0.018f;
        return new Shot(best.angle() + wobble, Math.min(1, best.power()));
    }

    /** How good the pot {@link #bestPot} found was. */
    private float potScore;

    /** The clearest pot from where the cue ball is, or null; its score is left in {@link #potScore}. */
    private Shot bestPot() {
        Ball cue = balls[0];
        Shot best = null;
        float bestScore = 0;
        for (Ball t : targets(turn)) {
            for (float[] p : POCKETS) {
                float tx = p[0] - t.x;
                float ty = p[1] - t.y;
                float toPocket = (float) Math.hypot(tx, ty);
                tx /= toPocket;
                ty /= toPocket;
                float gx = t.x - tx * 2 * R;
                float gy = t.y - ty * 2 * R;
                float cx = gx - cue.x;
                float cy = gy - cue.y;
                float toGhost = (float) Math.hypot(cx, cy);
                if (toGhost < 0.01f) continue;
                float cut = (cx * tx + cy * ty) / toGhost;
                if (cut < 0.25f) continue;
                if (!pathClear(cue.x, cue.y, gx, gy, t, null) || !pathClear(t.x, t.y, p[0], p[1], t, cue)) continue;
                float score = cut / (toGhost + toPocket);
                if (score <= bestScore) continue;
                bestScore = score;
                float speed = (float) Math.sqrt(2 * FRICTION * (toGhost + toPocket * 1.4f / (cut * cut))) + 25;
                best = new Shot((float) Math.atan2(cy, cx), speed / MAX_SHOT);
            }
        }
        potScore = bestScore;
        return best;
    }

    /** No ball but {@code skipA}/{@code skipB} comes within a ball's width of the path. */
    private boolean pathClear(float x1, float y1, float x2, float y2, Ball skipA, Ball skipB) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len2 = dx * dx + dy * dy;
        for (int i = 1; i < balls.length; i++) {
            Ball b = balls[i];
            if (b.pocketed || b == skipA || b == skipB) continue;
            float t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((b.x - x1) * dx + (b.y - y1) * dy) / len2));
            if (Math.hypot(b.x - (x1 + dx * t), b.y - (y1 + dy * t)) < 2 * R) return false;
        }
        return true;
    }

    /** For tests: one shot's outcome, as if those balls had just gone down and that one been hit first. */
    void resolve(int hitFirst, boolean scratch, int... pottedNow) {
        firstHit = hitFirst;
        scratched = scratch;
        potted.clear();
        for (int n : pottedNow) {
            potted.add(n);
            balls[n].pocketed = true;
        }
        if (scratch) balls[0].pocketed = true;
        endShot();
    }

    /** An online table as the other side sent it: every ball at rest where it says, whose turn, the groups, the result. */
    void restore(float[] xs, float[] ys, boolean[] down, int turn, boolean inHand, Group g0, Group g1, boolean over, int winner) {
        for (int i = 0; i < balls.length; i++) {
            Ball b = balls[i];
            b.x = xs[i];
            b.y = ys[i];
            b.vx = 0;
            b.vy = 0;
            b.pocketed = down[i];
        }
        this.turn = turn;
        this.inHand = inHand;
        groups[0] = g0;
        groups[1] = g1;
        this.over = over;
        this.winner = winner;
        moving = false;
        potted.clear();
        message = "";
    }

    public Ball ball(int number) {
        return balls[number];
    }

    public Ball[] balls() {
        return balls;
    }

    public Group group(int player) {
        return groups[player];
    }

    public int turn() {
        return turn;
    }

    public boolean inHand() {
        return inHand;
    }

    /** Closing speed of the hardest knock between balls in the last update, 0 for none. */
    public float impact() {
        return impact;
    }

    /** Speed into a cushion of the hardest bounce in the last update, 0 for none. */
    public float cushion() {
        return cushion;
    }

    public boolean moving() {
        return moving;
    }

    public boolean over() {
        return over;
    }

    public int winner() {
        return winner;
    }

    public String message() {
        return message;
    }
}
