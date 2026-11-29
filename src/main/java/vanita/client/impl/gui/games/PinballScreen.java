package vanita.client.impl.gui.games;

import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.games.GameDraw.Box;
import vanita.client.impl.gui.games.PinballLogic.Bumper;
import vanita.client.impl.gui.games.PinballLogic.Flipper;
import vanita.client.impl.gui.games.PinballLogic.Wall;

import java.util.Random;

final class PinballScreen extends GameScreen {

    private static final String KEY = "pinball";
    private static final int TRAIL = 10;
    private static final int TARGET_COLOR = 0xFF9A3D;
    private static final int GOLD = 0xFFD84D;

    private final GameScores scores;
    private final PinballLogic pinball = new PinballLogic(new Random());
    private final GameFx fx = new GameFx();
    private final Random random = new Random();
    /** The ball's last positions, oldest first from {@link #trailHead}, in table units. */
    private final float[][] trail = new float[TRAIL][2];
    private int trailHead;
    private int trailSize;
    private float clock;
    /** How long the slingshots still glow after a kick. */
    private float kickGlow;
    private boolean leftWas;
    private boolean rightWas;
    private boolean recorded;
    private boolean newBest;

    PinballScreen(GameScores scores) {
        this.scores = scores;
    }

    @Override
    String title() {
        return "Pinball";
    }

    @Override
    String blurb() {
        return "Flippers, bumpers, three balls";
    }

    @Override
    String best(GameScores scores) {
        return "Best " + scores.best(KEY);
    }

    @Override
    void reset() {
        pinball.reset();
        fx.clear();
        trailSize = 0;
        recorded = false;
        newBest = false;
    }

    @Override
    void update(float dt) {
        clock += dt;
        fx.update(dt);
        kickGlow = Math.max(0, kickGlow - dt);
        if (pinball.over()) {
            if (!recorded) {
                recorded = true;
                newBest = pinball.score() > 0 && scores.submit(KEY, pinball.score(), false);
                if (newBest) GameSound.win();
            }
            return;
        }
        boolean leftDown = held(InputConstants.KEY_A) || held(InputConstants.KEY_LEFT) || held(InputConstants.KEY_LSHIFT);
        boolean rightDown = held(InputConstants.KEY_D) || held(InputConstants.KEY_RIGHT) || held(InputConstants.KEY_RSHIFT);
        if ((leftDown && !leftWas) || (rightDown && !rightWas)) GameSound.click();
        leftWas = leftDown;
        rightWas = rightDown;
        pinball.flip(leftDown, rightDown);
        pinball.pull(held(InputConstants.KEY_SPACE) || held(InputConstants.KEY_DOWN) || held(InputConstants.KEY_S) || held(InputConstants.KEY_RETURN));
        pinball.update(dt);
        effects();
        trail[trailHead][0] = pinball.x();
        trail[trailHead][1] = pinball.y();
        trailHead = (trailHead + 1) % TRAIL;
        trailSize = pinball.inLane() ? 0 : Math.min(TRAIL, trailSize + 1);
    }

    private void effects() {
        float x = pinball.x();
        float y = pinball.y();
        if (pinball.happened(PinballLogic.BUMPER)) {
            fx.burst(x, y, 10, 60, GOLD, 1.2f, 0.35f);
            fx.shake(1.5f);
            GameSound.bounce(1.3f + random.nextFloat() * 0.4f);
        }
        if (pinball.happened(PinballLogic.KICK)) {
            kickGlow = 0.15f;
            fx.burst(x, y, 6, 50, 0xFFFFFF, 1, 0.25f);
            GameSound.hit(1.4f);
        }
        if (pinball.happened(PinballLogic.ROLLOVER)) GameSound.blip(1.5f);
        if (pinball.happened(PinballLogic.MULTIPLIER)) {
            fx.text("x" + pinball.multiplier(), 55, 30, GOLD);
            fx.flash(GOLD, 0.4f);
            GameSound.chime();
        }
        if (pinball.happened(PinballLogic.TARGET)) {
            fx.burst(x, y, 8, 40, TARGET_COLOR, 1.2f, 0.4f);
            GameSound.place();
        }
        if (pinball.happened(PinballLogic.TARGET_BANK)) {
            fx.text("Bank +" + PinballLogic.TARGET_BONUS * pinball.multiplier(), 89, 92, TARGET_COLOR);
            GameSound.bonus();
        }
        if (pinball.happened(PinballLogic.LAUNCHED)) GameSound.bounce(0.7f);
        if (pinball.happened(PinballLogic.SAVED)) {
            fx.text("Ball saved", 55, 150, 0x7FE0FF);
            GameSound.chime();
        }
        if (pinball.happened(PinballLogic.DRAINED)) {
            fx.flash(0xFF3030, 0.6f);
            fx.shake(4);
            GameSound.lose();
        }
        if (pinball.happened(PinballLogic.EXTRA)) {
            fx.text("Extra ball!", 55, 120, 0x7FFF8A);
            GameSound.win();
        }
    }

    @Override
    void keyPressed(int key) {
        if ((key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN) && pinball.over()) reset();
    }

    @Override
    void mouseClicked(double x, double y, int button) {
        if (pinball.over() && button == InputConstants.MOUSE_BUTTON_LEFT) reset();
    }

    @Override
    String status() {
        return "Score " + pinball.score() + "   Balls " + Math.max(0, pinball.ballsLeft()) + "   x" + pinball.multiplier();
    }

    @Override
    void render(GameDraw d, Box area) {
        Box frame = area.fit(PinballLogic.W / PinballLogic.H);
        float s = frame.w() / PinballLogic.W;
        d.card(frame.inset(-2));
        Box table = fx.shaken(frame);
        // A soft glow behind the bumpers, as if lit from above.
        d.circle(table.x() + 55 * s, table.y() + 62 * s, 34 * s, d.argb(d.accent(), 18));
        d.circle(table.x() + 55 * s, table.y() + 62 * s, 22 * s, d.argb(d.accent(), 18));
        int wall = d.argb(d.accent(), 230);
        int kick = d.argb(kickGlow > 0 ? GOLD : 0xFFFFFF, 230);
        for (Wall w : PinballLogic.WALLS) {
            d.line(table.x() + w.x1() * s, table.y() + w.y1() * s, table.x() + w.x2() * s, table.y() + w.y2() * s,
                    w.kicks() ? 1.6f * s : 0.9f * s, w.kicks() ? kick : wall);
        }
        rollovers(d, table, s);
        targets(d, table, s);
        bumpers(d, table, s);
        flipper(d, table, s, pinball.left);
        flipper(d, table, s, pinball.right);
        plunger(d, table, s);
        if (pinball.save() > 0 && !pinball.inLane() && (pinball.save() > 2 || (int) (clock * 6) % 2 == 0)) {
            d.centered("SAVE", table.x() + 55 * s, table.y() + 186 * s, d.argb(0x7FE0FF, 255));
        }
        if (!pinball.over()) ball(d, table, s);
        fx.render(d, table, s);
        if (pinball.resting() && !pinball.over() && pinball.plunger() == 0) {
            d.centered("Hold", table.x() + (PinballLogic.LANE_X + 118) / 2 * s, table.y() + 140 * s, d.muted());
            d.centered("Space", table.x() + (PinballLogic.LANE_X + 118) / 2 * s, table.y() + 140 * s + d.fontH() + 1, d.muted());
        }
        if (pinball.over()) {
            d.banner(frame, newBest ? "New best: " + pinball.score() : "Score " + pinball.score(), "Click or Space to play again");
        }
    }

    private void rollovers(GameDraw d, Box table, float s) {
        for (int i = 0; i < PinballLogic.ROLLOVER_X.length; i++) {
            float cx = table.x() + PinballLogic.ROLLOVER_X[i] * s;
            float cy = table.y() + PinballLogic.ROLLOVER_Y * s;
            if (pinball.lit(i)) {
                d.circle(cx, cy, 3.6f * s, d.argb(GOLD, 60));
                d.circle(cx, cy, 2.2f * s, d.argb(GOLD, 255));
            } else {
                d.circle(cx, cy, 2.2f * s, d.argb(0xFFFFFF, 50));
            }
        }
        d.centered("x" + (pinball.multiplier() + 1), table.x() + 55 * s, table.y() + 24 * s, d.argb(GOLD, 120));
    }

    private void targets(GameDraw d, Box table, float s) {
        for (int i = 0; i < PinballLogic.TARGETS.size(); i++) {
            Wall t = PinballLogic.TARGETS.get(i);
            float x1 = table.x() + t.x1() * s;
            float x2 = table.x() + t.x2() * s;
            float y = table.y() + t.y1() * s;
            if (pinball.dropped(i)) {
                d.rect(x1, y - 0.3f * s, x2, y + 0.3f * s, d.argb(TARGET_COLOR, 60));
            } else {
                d.rect(x1, y - 1.2f * s, x2, y + 1.2f * s, d.argb(TARGET_COLOR, 255));
                d.rect(x1, y - 1.2f * s, x2, y - 0.6f * s, d.argb(0xFFFFFF, 90));
            }
            // A light under each target: on once it is down.
            d.circle((x1 + x2) / 2, y + 5 * s, 1.1f * s, d.argb(pinball.dropped(i) ? TARGET_COLOR : 0xFFFFFF, pinball.dropped(i) ? 255 : 40));
        }
    }

    private void bumpers(GameDraw d, Box table, float s) {
        for (int i = 0; i < PinballLogic.BUMPERS.size(); i++) {
            Bumper b = PinballLogic.BUMPERS.get(i);
            float cx = table.x() + b.x() * s;
            float cy = table.y() + b.y() * s;
            boolean flash = pinball.bumperFlash(i) > 0;
            // An idle shimmer that runs round the three, and a big halo when hit.
            float idle = 0.5f + 0.5f * (float) Math.sin(clock * 3 - i * 2.1f);
            d.circle(cx, cy, b.r() * s * (flash ? 1.6f : 1.25f), d.argb(flash ? 0xFFFFFF : d.accent(), flash ? 90 : (int) (25 + 35 * idle)));
            d.circle(cx, cy, b.r() * s, flash ? d.argb(0xFFFFFF, 255) : d.argb(d.accent(), 255));
            d.circle(cx, cy, b.r() * s * 0.7f, d.argb(0x101018, 230));
            d.circle(cx, cy, b.r() * s * 0.4f, d.argb(flash ? 0xFFFFFF : GOLD, flash ? 255 : (int) (120 + 100 * idle)));
        }
    }

    private void ball(GameDraw d, Box table, float s) {
        float r = PinballLogic.BALL_R * s;
        for (int k = 0; k < trailSize; k++) {
            float[] p = trail[(trailHead - trailSize + k + TRAIL * 2) % TRAIL];
            float t = (k + 1) / (float) (trailSize + 1);
            d.circle(table.x() + p[0] * s, table.y() + p[1] * s, r * (0.4f + 0.5f * t), d.argb(d.accent(), (int) (70 * t)));
        }
        // Pulled back with the plunger.
        float drop = pinball.resting() ? pinball.plunger() * 2.5f : 0;
        float cx = table.x() + pinball.x() * s;
        float cy = table.y() + (pinball.y() + drop) * s;
        d.circle(cx, cy, r, d.argb(0xC8C8D4, 255));
        d.circle(cx - r * 0.15f, cy - r * 0.15f, r * 0.8f, d.argb(0xEEEEF6, 255));
        d.circle(cx - r * 0.4f, cy - r * 0.4f, r * 0.3f, d.argb(0xFFFFFF, 230));
    }

    /** The spring under the ball in the lane, and how hard it will fire. */
    private void plunger(GameDraw d, Box table, float s) {
        float cx = (PinballLogic.LANE_X + 118) / 2;
        float pull = pinball.plunger() * 2.5f;
        float top = table.y() + (197 + pull) * s;
        d.rect(table.x() + (cx - 3) * s, top - 0.6f * s, table.x() + (cx + 3) * s, top + 0.6f * s, d.argb(0xDDDDDD, 255));
        d.rect(table.x() + (cx - 0.5f) * s, top, table.x() + (cx + 0.5f) * s, table.y() + 200 * s, d.argb(0x999999, 255));
        if (pinball.plunger() <= 0) return;
        float meter = 40 * pinball.plunger();
        float mx = table.x() + (PinballLogic.LANE_X - 2.5f) * s;
        d.rect(mx, table.y() + (190 - 40) * s, mx + 1.5f * s, table.y() + 190 * s, d.argb(0xFFFFFF, 40));
        d.rect(mx, table.y() + (190 - meter) * s, mx + 1.5f * s, table.y() + 190 * s,
                d.argb(SnakeScreen.mix(0x5FD35F, 0xFF5040, pinball.plunger()), 255));
    }

    private void flipper(GameDraw d, Box table, float s, Flipper f) {
        float x1 = table.x() + f.px * s;
        float y1 = table.y() + f.py * s;
        float x2 = table.x() + f.tipX() * s;
        float y2 = table.y() + f.tipY() * s;
        float r = PinballLogic.FLIPPER_R * s;
        int body = d.argb(0xF0F0F8, 245);
        d.line(x1 + s * 0.6f, y1 + s * 0.8f, x2 + s * 0.6f, y2 + s * 0.8f, r * 2, d.argb(0x000000, 70));
        d.line(x1, y1, x2, y2, r * 2, body);
        d.circle(x1, y1, r, body);
        d.circle(x2, y2, r * 0.8f, body);
        // An accent stripe along the top.
        d.line(x1, y1, x2, y2, r * 0.6f, d.argb(d.accent(), 255));
        d.circle(x1, y1, r * 0.45f, d.argb(0x303040, 255));
    }
}
