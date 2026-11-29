package vanita.client.impl.gui.games;

import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.games.GameDraw.Box;

import java.util.List;
import java.util.Random;

/**
 * Pong against the computer, or, while there is one, the online match against another player ({@link PongOnline}):
 * each player sees their own paddle at the left.
 */
final class PongScreen extends GameScreen {

    private static final String WINS = "pong.wins";
    private static final String[] LEVELS = {"Easy", "Normal", "Hard"};
    private static final String HELP = "W/S or arrows - move while hitting to curve";
    private static final float PILL_H = 14;
    private static final int TRAIL = 14;

    private final GameScores scores;
    private final PongLogic pong = new PongLogic(new Random());
    private final GameFx fx = new GameFx();
    private final ChallengePicker picker = new ChallengePicker("pong");
    private final OnlineHud hud = new OnlineHud();
    private final float[] trailX = new float[TRAIL];
    private final float[] trailY = new float[TRAIL];
    private int trailHead;
    private int trailSize;
    /** Seconds the score just won stays lit. */
    private float playerGlow;
    private float aiGlow;
    private boolean recorded;
    private int accent = 0xFFFFFF;

    PongScreen(GameScores scores) {
        this.scores = scores;
    }

    @Override
    String title() {
        return "Ping Pong";
    }

    @Override
    String blurb() {
        return "First to " + PongLogic.TARGET + " against the computer";
    }

    @Override
    String best(GameScores scores) {
        return "Wins " + scores.best(WINS);
    }

    /** The online match while there is one, else null. */
    private static PongOnline online() {
        return PongOnline.current();
    }

    @Override
    String onlineGame() {
        return "pong";
    }

    @Override
    boolean pausable() {
        return online() == null;
    }

    private boolean over() {
        PongOnline match = online();
        return match != null ? match.ending() != OnlineMatch.Ending.NONE : pong.over();
    }

    @Override
    void reset() {
        PongOnline match = online();
        if (match != null) {
            // a match going on is not started over; an ended one gives way to the local game
            if (match.ending() == OnlineMatch.Ending.NONE) return;
            OnlineMatch.clear();
        }
        pong.reset();
        fx.clear();
        trailSize = 0;
        playerGlow = 0;
        aiGlow = 0;
        recorded = false;
    }

    @Override
    void closed() {
        picker.hide();
        PongOnline match = online();
        if (match == null) return;
        OnlineHud.close(match);
        reset();
    }

    @Override
    void left() {
        // update stops here, so the paddle would keep the last direction held
        PongOnline match = online();
        if (match != null) match.steer(0);
    }

    private void start(int level) {
        pong.level(level);
        reset();
    }

    private static int steering() {
        int dir = 0;
        if (held(InputConstants.KEY_UP) || held(InputConstants.KEY_W)) dir--;
        if (held(InputConstants.KEY_DOWN) || held(InputConstants.KEY_S)) dir++;
        return dir;
    }

    @Override
    void update(float dt) {
        fx.update(dt);
        playerGlow = Math.max(0, playerGlow - dt);
        aiGlow = Math.max(0, aiGlow - dt);
        PongOnline match = online();
        if (match != null) {
            match.steer(steering());
            OnlineHud.pump();
            hud.sound(match);
            PongOnline.View view = match.view();
            List<PongLogic.Event> events = match.takeEvents();
            // the first frame back after the page was away (dt 0) drops what piled up meanwhile
            boolean last = match.ending() != OnlineMatch.Ending.NONE;
            if (dt > 0) {
                for (PongLogic.Event event : events) {
                    // a paddle hit near the left is this player's; the final point is sounded by the HUD
                    effects(event, view.ballX(), view.ballY(), view.speed(), view.ballX() < PongLogic.W / 2, false, last);
                }
            }
            trail(view.ballX(), view.ballY(), view.serving());
            return;
        }
        if (pong.over()) {
            if (!recorded) {
                recorded = true;
                if (pong.playerWon()) scores.increment(WINS);
            }
            return;
        }
        // the ball waits while a challenge is being picked
        if (picker.open()) return;
        pong.move(steering());
        // Small steps keep a fast ball from skipping past a paddle on a slow frame.
        while (dt > 0) {
            float step = Math.min(dt, 1 / 120f);
            pong.update(step);
            effects(pong.event(), pong.ballX(), pong.ballY(), pong.speed(), pong.vx() > 0, pong.over() && pong.playerWon(), false);
            dt -= step;
        }
        trail(pong.ballX(), pong.ballY(), pong.serving());
    }

    private void trail(float x, float y, boolean serving) {
        if (serving) {
            trailSize = 0;
            return;
        }
        trailX[trailHead] = x;
        trailY[trailHead] = y;
        trailHead = (trailHead + 1) % TRAIL;
        trailSize = Math.min(TRAIL, trailSize + 1);
    }

    /**
     * {@code mine}: the player's paddle hit it; {@code won}: that point won the game (online the HUD sounds it);
     * {@code quiet}: the point ended an online match, whose result the HUD sounds instead.
     */
    private void effects(PongLogic.Event event, float x, float y, float speed, boolean mine, boolean won, boolean quiet) {
        switch (event) {
            case PADDLE -> {
                fx.burst(x, y, 10, 60, mine ? accent : 0xFFFFFF, 1.2f, 0.35f);
                fx.shake(Math.min(2.5f, speed / 120));
                GameSound.hit(0.8f + speed / 260);
            }
            case WALL -> {
                fx.burst(x, y, 4, 30, 0xFFFFFF, 0.9f, 0.25f);
                GameSound.bounce(1.4f);
            }
            case PLAYER_SCORES -> {
                playerGlow = 1;
                fx.flash(accent, 0.35f);
                if (!quiet) GameSound.pickup();
                if (won) GameSound.win();
            }
            case AI_SCORES -> {
                aiGlow = 1;
                fx.shake(3);
                fx.flash(0xFF3030, 0.35f);
                if (!quiet) GameSound.lose();
            }
            default -> {
            }
        }
    }

    @Override
    void keyPressed(int key) {
        if ((key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN) && over()) reset();
    }

    @Override
    void mouseClicked(double x, double y, int button) {
        // the picker's own buttons already took the click (GamesPage runs the drawn buttons first)
        if (picker.open()) return;
        if (over() && button == InputConstants.MOUSE_BUTTON_LEFT) reset();
    }

    @Override
    String status() {
        PongOnline match = online();
        if (match != null) return OnlineHud.status(match, HELP);
        return HELP + "   Wins " + scores.best(WINS);
    }

    private PongOnline.View localView() {
        return new PongOnline.View(pong.ballX(), pong.ballY(), pong.playerY(), pong.aiY(), pong.playerScore(), pong.aiScore(),
                pong.serving(), pong.speed());
    }

    @Override
    void render(GameDraw d, Box area) {
        accent = d.accent();
        PongOnline match = online();
        // a match that starts while the picker is up takes the field
        if (match != null) picker.hide();
        if (match != null) OnlineHud.bar(d, new Box(area.x(), area.y(), area.w(), PILL_H), match);
        else pills(d, area);
        PongOnline.View v = match != null ? match.view() : localView();

        Box space = new Box(area.x(), area.y() + PILL_H + 6, area.w(), area.h() - PILL_H - 6);
        Box field = fx.shaken(space.fit(PongLogic.W / PongLogic.H));
        float s = field.w() / PongLogic.W;
        d.card(field.inset(-2));
        d.rect(field.x(), field.y(), field.right(), field.bottom(), d.argb(0x05070C, 120));
        // The net and the centre circle.
        float mid = field.x() + field.w() / 2;
        for (float y = field.y() + 2; y < field.bottom() - 2; y += 8) {
            d.rect(mid - 0.5f, y, mid + 0.5f, Math.min(y + 4, field.bottom() - 2), d.argb(0xFFFFFF, 50));
        }
        float ring = 16 * s;
        d.circle(field.x() + field.w() / 2, field.y() + field.h() / 2, ring, d.argb(0xFFFFFF, 18));
        d.circle(field.x() + field.w() / 2, field.y() + field.h() / 2, ring - 1, d.argb(0x05070C, 200));

        score(d, String.valueOf(v.myScore()), field.x() + field.w() * 0.25f, field.y() + 6, playerGlow, accent);
        score(d, String.valueOf(v.theirScore()), field.x() + field.w() * 0.75f, field.y() + 6, aiGlow, 0xFF6060);

        paddle(d, field, s, PongLogic.PADDLE_INSET, v.myY(), accent);
        paddle(d, field, s, PongLogic.W - PongLogic.PADDLE_INSET - PongLogic.PADDLE_W, v.theirY(), 0xE8E8E8);

        float r = PongLogic.BALL / 2 * s;
        // Faster balls glow warmer.
        float heat = Math.min(1, (v.speed() - 110) / 150);
        int ballColor = SnakeScreen.mix(0xFFFFFF, 0xFFB04D, heat);
        for (int i = 0; i < trailSize; i++) {
            int index = Math.floorMod(trailHead - 1 - i, TRAIL);
            float t = 1 - i / (float) TRAIL;
            float tr = r * (0.3f + 0.7f * t);
            float tx = field.x() + trailX[index] * s;
            float ty = field.y() + trailY[index] * s;
            if (tx > field.x() && tx < field.right()) d.circle(tx, ty, tr, d.argb(ballColor, (int) (90 * t)));
        }
        float bx = field.x() + v.ballX() * s;
        float by = field.y() + v.ballY() * s;
        if (bx > field.x() - r && bx < field.right() + r) {
            if (v.serving()) {
                // A pulsing ring while it waits to be served.
                float pulse = (System.currentTimeMillis() % 600) / 600f;
                d.circle(bx, by, r * (1 + pulse * 2), d.argb(0xFFFFFF, (int) (80 * (1 - pulse))));
            }
            d.circle(bx, by, r * 1.8f, d.argb(ballColor, 40));
            d.circle(bx, by, r, d.argb(ballColor, v.serving() ? 150 : 255));
        }
        fx.render(d, field, s);
        if (match != null) {
            OnlineHud.banner(d, field, match);
        } else if (pong.over()) {
            d.banner(field, pong.playerWon() ? "You win " + pong.playerScore() + "-" + pong.aiScore() : "Computer wins " + pong.aiScore() + "-" + pong.playerScore(),
                    "Click or Space to play again");
        }
        if (picker.open() && !d.preview()) picker.render(d, field);
    }

    /** The level pills, then the button that challenges an online player. */
    private void pills(GameDraw d, Box area) {
        float pillW = 54;
        float gap = 4;
        float split = 10;
        float width = (LEVELS.length + 1) * pillW + (LEVELS.length - 1) * gap + split;
        float x = area.x() + (area.w() - width) / 2;
        for (int i = 0; i < LEVELS.length; i++) {
            int pick = i;
            d.button(new Box(x, area.y(), pillW, PILL_H), LEVELS[i], pong.level() == i, () -> start(pick));
            x += pillW + gap;
        }
        x += split - gap;
        d.button(new Box(x, area.y(), pillW, PILL_H), "Challenge", picker.open(), () -> {
            if (picker.open()) picker.hide();
            else picker.show();
            GameSound.click();
        });
    }

    /** A big score digit, lit for a moment after it changes. */
    private static void score(GameDraw d, String text, float x, float y, float glow, int color) {
        float scale = 2 + glow * 0.8f;
        var g = d.graphics();
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        d.centered(text, 0, 0, d.argb(SnakeScreen.mix(0xFFFFFF, color, glow), 110 + (int) (145 * glow)));
        g.pose().popMatrix();
    }

    private static void paddle(GameDraw d, Box field, float s, float x, float centreY, int color) {
        float px = field.x() + x * s;
        float py = field.y() + (centreY - PongLogic.PADDLE_H / 2) * s;
        float w = PongLogic.PADDLE_W * s;
        float h = PongLogic.PADDLE_H * s;
        d.round(px - w * 0.6f, py - w * 0.6f, px + w * 1.6f, py + h + w * 0.6f, w, d.argb(color, 40));
        d.round(px, py, px + w, py + h, w / 2, d.argb(color, 255));
        d.round(px + w * 0.2f, py + w * 0.4f, px + w * 0.5f, py + h - w * 0.4f, w / 4, d.argb(0xFFFFFF, 90));
    }
}
