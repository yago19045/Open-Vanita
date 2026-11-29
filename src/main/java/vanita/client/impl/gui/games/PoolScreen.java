package vanita.client.impl.gui.games;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.games.GameDraw.Box;
import vanita.client.impl.gui.games.PoolLogic.Ball;
import vanita.client.impl.gui.games.PoolLogic.Group;

import java.util.Arrays;
import java.util.Random;

/** Eight-ball against the computer, or, while there is one, the online match against another player ({@link PoolOnline}). */
final class PoolScreen extends GameScreen {

    private static final String WINS = "pool.wins";
    /** Ball colours 1-7; 9-15 reuse them with a white band. */
    private static final int[] COLOR = {0xF2C230, 0x2E5FD9, 0xD9342B, 0x7A3DB8, 0xF07F1F, 0x2E9E4F, 0x8C2131};
    private static final int CLOTH = 0x1F6B45;
    private static final float RAIL = 7;
    private static final float PILL_H = 14;
    private static final float CHALLENGE_W = 60;
    /** Mouse distance from the cue ball, in table units, that makes a full-power shot. */
    private static final float FULL_PULL = 70;
    private static final float AI_DELAY = 1.0f;
    /** Seconds a ball takes to drop into its pocket. */
    private static final float SINK = 0.3f;

    private final GameScores scores;
    /** The game against the computer. */
    private final PoolLogic local = new PoolLogic(new Random());
    private final GameFx fx = new GameFx();
    private final ChallengePicker picker = new ChallengePicker("pool");
    private final OnlineHud hud = new OnlineHud();
    private Box table;
    private float scale;
    private float aiWait;
    private boolean aiPlaced;
    /** The player has put the cue ball down this ball in hand; a right click picks it up again. */
    private boolean placed;
    private boolean wasMoving;
    private boolean recorded;
    private float clock;
    private float lastKnock;
    /** The table the pocket animations follow: switching between the local and the online one starts them over. */
    private PoolLogic shown;
    /** Per ball: whether it was down last frame, and how long it still takes to drop, from where to which pocket. */
    private final boolean[] down = new boolean[16];
    private final float[] sink = new float[16];
    private final float[][] sinkFrom = new float[16][2];
    private final float[][] sinkTo = new float[16][2];

    PoolScreen(GameScores scores) {
        this.scores = scores;
    }

    @Override
    String title() {
        return "Pool";
    }

    @Override
    String blurb() {
        return "Eight-ball against the computer";
    }

    @Override
    String best(GameScores scores) {
        return "Wins " + scores.best(WINS);
    }

    @Override
    boolean realtime() {
        return false;
    }

    /** The online match while there is one, else null. */
    private static PoolOnline online() {
        return PoolOnline.current();
    }

    @Override
    String onlineGame() {
        return "pool";
    }

    @Override
    boolean pausable() {
        return online() == null;
    }

    /** The table shown: the online match's, else the local one. */
    private PoolLogic pool() {
        PoolOnline match = online();
        return match != null ? match.pool() : local;
    }

    /** The player's number on the table shown: 0 locally (the computer is 1), the match's online. */
    private int me() {
        PoolOnline match = online();
        return match != null ? match.me() : 0;
    }

    private boolean over() {
        PoolOnline match = online();
        return match != null ? match.ending() != OnlineMatch.Ending.NONE : local.over();
    }

    @Override
    void reset() {
        PoolOnline match = online();
        if (match != null) {
            // a match going on is not started over; an ended one gives way to the local game
            if (match.ending() == OnlineMatch.Ending.NONE) return;
            OnlineMatch.clear();
        }
        local.reset();
        fx.clear();
        aiWait = AI_DELAY;
        aiPlaced = false;
        placed = false;
        wasMoving = false;
        recorded = false;
        Arrays.fill(down, false);
        Arrays.fill(sink, 0);
        shown = null;
    }

    @Override
    void left() {
        // the match rolls on while the page is away: what dropped meanwhile does not sound on return
        if (online() != null) shown = null;
    }

    @Override
    void closed() {
        picker.hide();
        PoolOnline match = online();
        if (match == null) return;
        OnlineHud.close(match);
        reset();
    }

    @Override
    void update(float dt) {
        clock += dt;
        fx.update(dt);
        for (int i = 0; i < sink.length; i++) sink[i] = Math.max(0, sink[i] - dt);
        PoolLogic pool = pool();
        if (pool != shown) {
            // another table: what is down already does not drop again
            shown = pool;
            for (Ball b : pool.balls()) down[b.number] = b.pocketed;
            Arrays.fill(sink, 0);
            wasMoving = pool.moving();
            placed = false;
        }
        PoolOnline match = online();
        if (match != null) {
            // the match rolls the shots in its own fixed steps; the screen sounds them and the result
            OnlineHud.pump();
            hud.sound(match);
            float impact = match.takeImpact();
            float cushion = match.takeCushion();
            // the first frame back after the page was away (dt 0) drops what piled up meanwhile; a table put down
            // at rest (a sync, MOVED) is only redrawn: pots sound only while the balls rolled here
            if (dt > 0) sounds(pool, impact, cushion, wasMoving || pool.moving());
            else quiet(pool);
            if (!pool.inHand()) placed = false;
            return;
        }
        local.update(dt);
        sounds(local, local.impact(), local.cushion(), true);
        if (!local.inHand()) placed = false;
        if (local.over()) {
            if (!recorded) {
                recorded = true;
                if (local.winner() == 0) {
                    scores.increment(WINS);
                    GameSound.win();
                } else {
                    GameSound.lose();
                }
            }
            return;
        }
        if (local.moving() || local.turn() != 1) {
            aiWait = AI_DELAY;
            aiPlaced = false;
            return;
        }
        aiWait -= dt;
        if (local.inHand() && !aiPlaced && aiWait < AI_DELAY / 2) {
            aiPlaced = true;
            local.aiPlace();
            GameSound.place();
        }
        if (aiWait > 0) return;
        PoolLogic.Shot shot = local.aiShot();
        local.shoot(shot.angle(), shot.power());
        GameSound.hit(0.7f + shot.power() * 0.5f);
    }

    /** The table as it stands, taken in without a sound or a drop. */
    private void quiet(PoolLogic pool) {
        for (Ball b : pool.balls()) down[b.number] = b.pocketed;
        wasMoving = pool.moving();
    }

    /**
     * Knocks, cushions and pots since the last frame, and the start of each drop into a pocket. {@code rolled}: the
     * balls moved here, so a ball now down was potted rather than put there by a table that came.
     */
    private void sounds(PoolLogic pool, float impact, float cushion, boolean rolled) {
        if (impact > 15 && clock - lastKnock > 0.04f) {
            lastKnock = clock;
            GameSound.hit(0.8f + Math.min(1, impact / PoolLogic.MAX_SHOT));
        }
        if (cushion > 40) GameSound.bounce(1.3f);
        for (Ball b : pool.balls()) {
            if (rolled && b.pocketed && !down[b.number]) {
                sink[b.number] = SINK;
                sinkFrom[b.number][0] = b.x;
                sinkFrom[b.number][1] = b.y;
                sinkTo[b.number] = nearestPocket(b.x, b.y);
                fx.burst(sinkTo[b.number][0], sinkTo[b.number][1], 8, 12, b.number == 0 ? 0xF5F3EA : color(b.number), 0.9f, 0.4f);
                if (b.number == 0) GameSound.lose();
                else GameSound.pickup();
            }
            down[b.number] = b.pocketed;
        }
        // A foul shows as ball in hand once the balls stop.
        if (wasMoving && !pool.moving() && pool.inHand() && !pool.over()) GameSound.bounce(0.6f);
        wasMoving = pool.moving();
    }

    private static float[] nearestPocket(float x, float y) {
        float[] best = PoolLogic.POCKETS[0];
        for (float[] p : PoolLogic.POCKETS) {
            if (Math.hypot(x - p[0], y - p[1]) < Math.hypot(x - best[0], y - best[1])) best = p;
        }
        return best;
    }

    /** The player may shoot (or place): their turn, the balls still; online also not held by a drop. */
    private boolean aiming() {
        PoolOnline match = online();
        if (match != null) return match.myTurn() && !OnlineHud.held();
        return !local.over() && !local.moving() && local.turn() == 0;
    }

    /** The player has ball in hand and is still choosing where to put it. */
    private boolean holding() {
        return aiming() && pool().inHand() && !placed;
    }

    @Override
    void keyPressed(int key) {
        if ((key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN) && over()) reset();
    }

    @Override
    void mouseClicked(double x, double y, int button) {
        // the picker's own buttons already took the click (GamesPage runs the drawn buttons first)
        if (picker.open()) return;
        if (over()) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) reset();
            return;
        }
        if (!aiming() || table == null) return;
        PoolLogic pool = pool();
        PoolOnline match = online();
        float tx = (float) ((x - table.x()) / scale);
        float ty = (float) ((y - table.y()) / scale);
        if (button == InputConstants.MOUSE_BUTTON_RIGHT && pool.inHand() && placed) {
            placed = false;
            GameSound.click();
            return;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return;
        if (holding()) {
            boolean put;
            if (match != null) {
                JsonObject data = match.place(tx, ty);
                OnlineHud.send(data);
                put = data != null;
            } else {
                put = local.place(tx, ty);
            }
            if (put) {
                placed = true;
                GameSound.place();
            }
            return;
        }
        Ball cue = pool.ball(0);
        float power = power(tx, ty);
        float angle = (float) Math.atan2(ty - cue.y, tx - cue.x);
        if (match != null) {
            JsonObject data = match.shoot(angle, power);
            if (data == null) return;
            OnlineHud.send(data);
        } else {
            local.shoot(angle, power);
        }
        GameSound.hit(0.7f + power * 0.5f);
    }

    private float power(float tx, float ty) {
        Ball cue = pool().ball(0);
        return Math.max(0.05f, Math.min(1, (float) Math.hypot(tx - cue.x, ty - cue.y) / FULL_PULL));
    }

    @Override
    String status() {
        PoolLogic pool = pool();
        PoolOnline match = online();
        String turn;
        if (match != null && !match.ready()) turn = "Waiting for the rack";
        else if (pool.over()) turn = "";
        else if (pool.moving() || (match != null && match.awaiting())) turn = "Rolling...";
        else if (pool.turn() != me()) turn = match != null ? match.opponent() + "'s shot" : "Computer's shot";
        else if (holding()) turn = "Ball in hand: click to place";
        else turn = pool.inHand() ? "Your shot (right click moves the ball)" : "Your shot";
        String line = groupName(pool, me()) + turn;
        return match != null ? OnlineHud.status(match, line) : line;
    }

    private static String groupName(PoolLogic pool, int player) {
        Group group = pool.group(player);
        if (group == Group.NONE) return "";
        return "You: " + (group == Group.SOLIDS ? "solids " : "stripes ") + pool.remaining(group) + " left   ";
    }

    private static int color(int number) {
        return number == 8 ? 0x111111 : COLOR[(number - 1) % 8];
    }

    @Override
    void render(GameDraw d, Box area) {
        PoolOnline match = online();
        // a match that starts while the picker is up takes the table
        if (match != null) picker.hide();
        Box row = new Box(area.x(), area.y(), area.w(), PILL_H);
        if (match != null) {
            OnlineHud.bar(d, row, match);
        } else {
            d.button(new Box(area.x() + (area.w() - CHALLENGE_W) / 2, area.y(), CHALLENGE_W, PILL_H), "Challenge", picker.open(), () -> {
                if (picker.open()) picker.hide();
                else picker.show();
                GameSound.click();
            });
        }
        PoolLogic pool = pool();
        Box space = new Box(area.x(), area.y() + PILL_H + 4, area.w(), area.h() - PILL_H - 4);
        Box outer = space.inset(2).fit((PoolLogic.W + 2 * RAIL) / (PoolLogic.H + 2 * RAIL));
        scale = outer.w() / (PoolLogic.W + 2 * RAIL);
        table = new Box(outer.x() + RAIL * scale, outer.y() + RAIL * scale, PoolLogic.W * scale, PoolLogic.H * scale);
        d.round(outer.x(), outer.y(), outer.right(), outer.bottom(), 4 * scale, d.argb(0x3B2618, 255));
        d.round(outer.x() + scale, outer.y() + scale, outer.right() - scale, outer.bottom() - scale, 3 * scale, d.argb(0x5A3A22, 255));
        // The cloth, a little lighter in the middle as if lit from above.
        d.rect(table.x(), table.y(), table.right(), table.bottom(), d.argb(CLOTH, 255));
        d.round(table.x() + table.w() * 0.15f, table.y() + table.h() * 0.15f, table.right() - table.w() * 0.15f,
                table.bottom() - table.h() * 0.15f, table.h() * 0.3f, d.argb(0x2C8A5A, 70));
        // Diamonds on the rails.
        for (int k = 1; k < 8; k++) {
            if (k == 4) continue;
            float x = table.x() + table.w() * k / 8;
            d.circle(x, outer.y() + RAIL * scale / 2, 0.6f * scale, d.argb(0xE8DCC0, 200));
        }
        // The head string, where a scratched cue ball comes back.
        float head = table.x() + PoolLogic.HEAD_X * scale;
        d.rect(head - 0.25f, table.y(), head + 0.25f, table.bottom(), d.argb(0xFFFFFF, 40));
        for (float[] p : PoolLogic.POCKETS) {
            float px = table.x() + p[0] * scale;
            float py = table.y() + p[1] * scale;
            d.circle(px, py, PoolLogic.POCKET_R * scale, d.argb(0x2A1A10, 255));
            d.circle(px, py, PoolLogic.POCKET_R * scale * 0.85f, d.argb(0x0A0A0A, 255));
        }
        // the guest's table is only drawn once the host's rack came
        boolean racked = match == null || match.ready();
        if (racked) {
            potted(d, pool, outer);
            boolean holding = holding() && !d.preview() && !picker.open();
            if (aiming() && !holding && !d.preview() && !picker.open()) aim(d, pool);
            for (Ball b : pool.balls()) {
                if (b.number == 0 && holding) continue;
                if (!b.pocketed) {
                    ball(d, table.x() + b.x * scale, table.y() + b.y * scale, PoolLogic.R * scale, b.number, true);
                } else if (sink[b.number] > 0) {
                    float t = 1 - sink[b.number] / SINK;
                    float x = sinkFrom[b.number][0] + (sinkTo[b.number][0] - sinkFrom[b.number][0]) * t;
                    float y = sinkFrom[b.number][1] + (sinkTo[b.number][1] - sinkFrom[b.number][1]) * t;
                    ball(d, table.x() + x * scale, table.y() + y * scale, PoolLogic.R * scale * (1 - t * 0.7f), b.number, false);
                }
            }
            if (holding) inHand(d, pool);
        } else {
            d.centered("Waiting for the rack", table.x() + table.w() / 2, table.y() + table.h() / 2 - d.fontH() / 2f, d.muted());
        }
        fx.render(d, table, scale);
        if (match != null) {
            OnlineHud.banner(d, table, match);
        } else {
            String message = local.message();
            if (!message.isEmpty() && !local.over()) {
                d.centered(message, table.x() + table.w() / 2, outer.bottom() + 3, d.muted());
            }
            if (local.over()) {
                d.banner(table, local.winner() == 0 ? "You win!" : "Computer wins", "Click or Space to play again");
            }
        }
        if (picker.open() && !d.preview()) picker.render(d, table);
    }

    /** The balls already down, along the bottom rail: solids from the left, stripes from the right. */
    private void potted(GameDraw d, PoolLogic pool, Box outer) {
        float y = outer.bottom() - RAIL * scale / 2;
        float r = PoolLogic.R * scale * 0.75f;
        int solids = 0;
        int stripes = 0;
        for (Ball b : pool.balls()) {
            if (!b.pocketed || b.number == 0 || b.number == 8 || sink[b.number] > 0) continue;
            float x = b.number < 8
                    ? table.x() + (10 + solids++ * 6) * scale
                    : table.right() - (10 + stripes++ * 6) * scale;
            ball(d, x, y, r, b.number, false);
        }
    }

    private void ball(GameDraw d, float cx, float cy, float r, int number, boolean shadow) {
        if (shadow) d.circle(cx + r * 0.25f, cy + r * 0.3f, r, d.argb(0x000000, 70));
        if (number == 0) {
            d.circle(cx, cy, r, d.argb(0xF5F3EA, 255));
        } else if (number <= 8) {
            d.circle(cx, cy, r, d.argb(color(number), 255));
            d.circle(cx, cy, r * 0.42f, d.argb(0xF5F3EA, 255));
        } else {
            // Stripes: white, with a coloured band across the middle.
            d.circle(cx, cy, r, d.argb(0xF5F3EA, 255));
            d.round(cx - r, cy - r * 0.5f, cx + r, cy + r * 0.5f, r * 0.4f, d.argb(color(number), 255));
            d.circle(cx, cy, r * 0.32f, d.argb(0xF5F3EA, 255));
        }
        // A highlight from the lamp above.
        d.circle(cx - r * 0.35f, cy - r * 0.4f, r * 0.28f, d.argb(0xFFFFFF, 150));
    }

    /** The cue ball under the mouse, ringed green where it may go and red where it may not. */
    private void inHand(GameDraw d, PoolLogic pool) {
        float tx = Math.max(0, Math.min(PoolLogic.W, (d.mouseX() - table.x()) / scale));
        float ty = Math.max(0, Math.min(PoolLogic.H, (d.mouseY() - table.y()) / scale));
        float x = table.x() + tx * scale;
        float y = table.y() + ty * scale;
        float r = PoolLogic.R * scale;
        float pulse = 0.5f + 0.5f * (float) Math.sin(clock * 6);
        d.circle(x, y, r * (1.5f + pulse * 0.25f), d.argb(pool.canPlace(tx, ty) ? 0x5FD35F : 0xFF5050, 90));
        ball(d, x, y, r, 0, true);
    }

    /** The cue line to the first ball it would meet, a ghost ball where they touch, and the power. */
    private void aim(GameDraw d, PoolLogic pool) {
        Ball cue = pool.ball(0);
        float tx = (d.mouseX() - table.x()) / scale;
        float ty = (d.mouseY() - table.y()) / scale;
        float len = (float) Math.hypot(tx - cue.x, ty - cue.y);
        if (len < 0.01f) return;
        float dx = (tx - cue.x) / len;
        float dy = (ty - cue.y) / len;
        float hit = Float.MAX_VALUE;
        Ball target = null;
        for (int i = 1; i < 16; i++) {
            Ball b = pool.ball(i);
            if (b.pocketed) continue;
            // Where along the line the cue ball would first touch b.
            float along = (b.x - cue.x) * dx + (b.y - cue.y) * dy;
            if (along <= 0) continue;
            float side2 = (float) (Math.pow(b.x - cue.x, 2) + Math.pow(b.y - cue.y, 2)) - along * along;
            float reach = 4 * PoolLogic.R * PoolLogic.R;
            if (side2 > reach) continue;
            float touch = along - (float) Math.sqrt(reach - side2);
            if (touch < hit) {
                hit = touch;
                target = b;
            }
        }
        float max = hit == Float.MAX_VALUE ? 260 : hit;
        // Clip to the cloth, so the line stops at a cushion.
        max = Math.min(max, toEdge(cue.x, dx, PoolLogic.W));
        max = Math.min(max, toEdge(cue.y, dy, PoolLogic.H));
        float sx = table.x() + cue.x * scale;
        float sy = table.y() + cue.y * scale;
        float ex = table.x() + (cue.x + dx * max) * scale;
        float ey = table.y() + (cue.y + dy * max) * scale;
        d.line(sx, sy, ex, ey, 0.5f, d.argb(0xFFFFFF, 140));
        if (target != null && hit <= max) {
            d.circle(ex, ey, PoolLogic.R * scale, d.argb(0xFFFFFF, 70));
            // Where the object ball will head: from the ghost ball through its centre.
            float ox = target.x - (cue.x + dx * hit);
            float oy = target.y - (cue.y + dy * hit);
            float ol = (float) Math.hypot(ox, oy);
            if (ol > 0.01f) {
                float bx = table.x() + target.x * scale;
                float by = table.y() + target.y * scale;
                d.line(bx, by, bx + ox / ol * 14 * scale, by + oy / ol * 14 * scale, 0.5f, d.argb(0xFFFFFF, 70));
            }
        }
        // The cue stick behind the ball, drawn back further for a harder shot: tip, shaft, wrap and butt.
        float power = power(tx, ty);
        float back = (PoolLogic.R + 2 + power * 14) * scale;
        stick(d, sx, sy, dx, dy, back, 1.5f, d.argb(0x9ED0FF, 255), 1.3f);
        stick(d, sx, sy, dx, dy, back + 1.5f * scale, 38, d.argb(0xE0C08A, 255), 1.4f);
        stick(d, sx, sy, dx, dy, back + 39.5f * scale, 6, d.argb(0x222222, 255), 1.7f);
        stick(d, sx, sy, dx, dy, back + 45.5f * scale, 18, d.argb(0x6B3B1E, 255), 1.9f);
        float barW = table.w() * 0.3f;
        float barX = table.x() + (table.w() - barW) / 2;
        float barY = table.y() - RAIL * scale - 6;
        d.rect(barX, barY, barX + barW, barY + 3, d.argb(0xFFFFFF, 50));
        d.rect(barX, barY, barX + barW * power, barY + 3, d.argb(SnakeScreen.mix(0x5FD35F, 0xFF5040, power), 255));
    }

    /** One piece of the cue, {@code from} pixels behind the ball and {@code length} table units long. */
    private void stick(GameDraw d, float sx, float sy, float dx, float dy, float from, float length, int color, float width) {
        float to = from + length * scale;
        d.line(sx - dx * from, sy - dy * from, sx - dx * to, sy - dy * to, width * scale, color);
    }

    private static float toEdge(float from, float dir, float size) {
        if (dir > 0) return (size - PoolLogic.R - from) / dir;
        if (dir < 0) return (from - PoolLogic.R) / -dir;
        return Float.MAX_VALUE;
    }
}
