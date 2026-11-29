package vanita.client.impl.gui.games;

import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.games.GameDraw.Box;
import vanita.client.impl.gui.games.OrbLogic.Dir;
import vanita.client.impl.gui.games.OrbLogic.Mover;

import java.util.Random;

final class OrbScreen extends GameScreen {

    private static final String KEY = "orbrun";
    private static final int DRONE = 0xFF4D5E;
    private static final int FROZEN = 0x5AA9FF;
    private static final int FRUIT = 0xFF7AD9;
    /** Frozen drones start blinking this long before they wake. */
    private static final float WARN = 1.5f;
    /** How long the new maze takes to fade in after a level change. */
    private static final float FADE_IN = 0.4f;

    private final GameScores scores;
    private final OrbLogic orb = new OrbLogic(new Random());
    private final GameFx fx = new GameFx();
    private float clock;
    private float fadeIn;
    private boolean wasBlinkOn;
    private boolean wasTransition;
    private boolean recorded;
    private boolean newBest;

    OrbScreen(GameScores scores) {
        this.scores = scores;
    }

    @Override
    String title() {
        return "Orb Run";
    }

    @Override
    String blurb() {
        return "Grab the orbs, dodge the drones";
    }

    @Override
    String best(GameScores scores) {
        return "Best " + scores.best(KEY);
    }

    @Override
    void reset() {
        orb.reset();
        fx.clear();
        fadeIn = 0;
        recorded = false;
        newBest = false;
    }

    @Override
    void update(float dt) {
        clock += dt;
        fx.update(dt);
        fadeIn = Math.max(0, fadeIn - dt);
        if (orb.over()) {
            if (!recorded) {
                recorded = true;
                newBest = orb.score() > 0 && scores.submit(KEY, orb.score(), false);
                if (newBest) GameSound.win();
            }
            return;
        }
        orb.update(dt);
        effects();
        boolean transition = orb.transition() > 0;
        if (wasTransition && !transition) fadeIn = FADE_IN;
        wasTransition = transition;
    }

    private void effects() {
        Mover p = orb.player();
        if (orb.happened(OrbLogic.ORB)) {
            fx.burst(p.x + 0.5f, p.y + 0.5f, 3, 2, 0xFFE9A8, 0.12f, 0.25f);
            GameSound.tick();
        }
        if (orb.happened(OrbLogic.CELL)) {
            fx.burst(p.x + 0.5f, p.y + 0.5f, 16, 5, 0x66E0FF, 0.2f, 0.5f);
            fx.flash(FROZEN, 0.5f);
            GameSound.chime();
        }
        if (orb.happened(OrbLogic.FRUIT_SHOWS)) {
            fx.burst(orb.fruitX() + 0.5f, orb.fruitY() + 0.5f, 12, 4, FRUIT, 0.2f, 0.5f);
            GameSound.pop();
        }
        if (orb.happened(OrbLogic.FRUIT)) {
            fx.burst(p.x + 0.5f, p.y + 0.5f, 18, 5, FRUIT, 0.22f, 0.6f);
            fx.text("+" + OrbLogic.FRUIT_POINTS * orb.level(), p.x + 0.5f, p.y, FRUIT);
            GameSound.bonus();
        }
        if (orb.happened(OrbLogic.CAUGHT)) {
            fx.burst(p.x + 0.5f, p.y + 0.5f, 30, 6, 0xFFFFFF, 0.22f, 0.9f);
            fx.shake(4);
            fx.flash(0xFF3030, 0.6f);
            GameSound.lose();
        }
        if (orb.happened(OrbLogic.LEVEL)) {
            fx.text("+500", p.x + 0.5f, p.y, 0xFFE9A8);
            GameSound.win();
        }
        // A tick with each blink as the freeze runs out.
        boolean blinkOn = warning() && blink();
        if (blinkOn && !wasBlinkOn) GameSound.blip(0.8f);
        wasBlinkOn = blinkOn;
    }

    private boolean warning() {
        return orb.frozen() > 0 && orb.frozen() < WARN;
    }

    private boolean blink() {
        return (int) (clock * 8) % 2 == 0;
    }

    @Override
    void keyPressed(int key) {
        switch (key) {
            case InputConstants.KEY_UP, InputConstants.KEY_W -> orb.steer(Dir.UP);
            case InputConstants.KEY_DOWN, InputConstants.KEY_S -> orb.steer(Dir.DOWN);
            case InputConstants.KEY_LEFT, InputConstants.KEY_A -> orb.steer(Dir.LEFT);
            case InputConstants.KEY_RIGHT, InputConstants.KEY_D -> orb.steer(Dir.RIGHT);
            case InputConstants.KEY_SPACE, InputConstants.KEY_RETURN -> {
                if (orb.over()) reset();
            }
            default -> {
            }
        }
    }

    @Override
    void mouseClicked(double x, double y, int button) {
        if (orb.over() && button == InputConstants.MOUSE_BUTTON_LEFT) reset();
    }

    @Override
    String status() {
        return "Level " + orb.level() + "   Lives " + Math.max(0, orb.lives()) + "   Score " + orb.score();
    }

    @Override
    void render(GameDraw d, Box area) {
        float tile = (float) Math.floor(Math.min(area.w() / OrbLogic.W, area.h() / OrbLogic.H));
        float w = tile * OrbLogic.W;
        float h = tile * OrbLogic.H;
        Box frame = new Box(area.x() + (area.w() - w) / 2, area.y() + (area.h() - h) / 2, w, h);
        d.rect(frame.x(), frame.y(), frame.right(), frame.bottom(), d.argb(0x07070C, 200));
        Box maze = fx.shaken(frame);
        // Walls flash white as a cleared level ends.
        float done = orb.transition() > 0 ? 1 - orb.transition() / OrbLogic.LEVEL_PAUSE : 0;
        int wallColor = SnakeScreen.mix(d.accent(), 0xFFFFFF, done > 0 && (int) (clock * 10) % 2 == 0 ? 0.6f : 0);
        int wall = d.argb(wallColor, 150);
        for (int y = 0; y < OrbLogic.H; y++) {
            for (int x = 0; x < OrbLogic.W; x++) {
                float px = maze.x() + x * tile;
                float py = maze.y() + y * tile;
                if (orb.wall(x, y)) {
                    d.round(px + 0.5f, py + 0.5f, px + tile - 0.5f, py + tile - 0.5f, tile / 4, wall);
                } else if (orb.orb(x, y)) {
                    float twinkle = 0.85f + 0.15f * (float) Math.sin(clock * 4 + x * 1.3f + y * 0.7f);
                    d.circle(px + tile / 2, py + tile / 2, Math.max(0.8f, tile * 0.12f * twinkle), d.argb(0xFFE9A8, 230));
                } else if (orb.cell(x, y)) {
                    float pulse = 0.3f + 0.08f * (float) Math.sin(clock * 6.5f);
                    d.circle(px + tile / 2, py + tile / 2, tile * (pulse + 0.15f), d.argb(0x66E0FF, 50));
                    d.circle(px + tile / 2, py + tile / 2, tile * pulse, d.argb(0x66E0FF, 255));
                }
            }
        }
        fruit(d, maze, tile);
        for (Mover drone : orb.drones()) drone(d, maze, tile, drone);
        if (!orb.over()) player(d, maze, tile);
        fx.render(d, maze, tile);
        if (done > 0) {
            d.rect(frame.x(), frame.y(), frame.right(), frame.bottom(), d.argb(0x07070C, (int) (230 * Math.min(1, done * 1.6f))));
            d.centered("Level " + orb.level(), frame.x() + frame.w() / 2, frame.y() + frame.h() / 2 - d.fontH() / 2f,
                    d.argb(d.accent(), (int) (255 * Math.min(1, done * 3))));
        } else if (fadeIn > 0) {
            d.rect(frame.x(), frame.y(), frame.right(), frame.bottom(), d.argb(0x07070C, (int) (230 * fadeIn / FADE_IN)));
        }
        if (orb.over()) {
            d.banner(frame, newBest ? "New best: " + orb.score() : "Caught! Score " + orb.score(), "Click or Space to play again");
        }
    }

    /** A pink gem that spins slowly, blinking when it is about to go. */
    private void fruit(GameDraw d, Box maze, float tile) {
        if (orb.fruitX() < 0 || (orb.fruitLeft() < 2.5f && (int) (clock * 6) % 2 == 0)) return;
        float cx = maze.x() + (orb.fruitX() + 0.5f) * tile;
        float cy = maze.y() + (orb.fruitY() + 0.5f) * tile;
        float r = tile * (0.36f + 0.04f * (float) Math.sin(clock * 5));
        d.circle(cx, cy, r * 1.5f, d.argb(FRUIT, 50));
        float spin = clock * 2;
        for (int k = 0; k < 4; k++) {
            double a = spin + k * Math.PI / 2;
            d.line(cx, cy, cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, r * 0.9f, d.argb(FRUIT, 255));
        }
        d.circle(cx, cy, r * 0.45f, d.argb(0xFFFFFF, 200));
    }

    private void drone(GameDraw d, Box maze, float tile, Mover drone) {
        float[] at = at(maze, tile, drone, orb.droneProgress(drone));
        float r = tile * 0.38f;
        boolean frozen = orb.frozen() > 0;
        boolean thawing = warning() && blink();
        int body = frozen && !thawing ? FROZEN : DRONE;
        // A faint glow, then the body with a little bob.
        float bob = frozen ? 0 : (float) Math.sin(clock * 8 + drone.homeX) * tile * 0.04f;
        float cy = at[1] + bob;
        d.circle(at[0], cy, r * 1.35f, d.argb(body, 35));
        d.round(at[0] - r, cy - r, at[0] + r, cy + r, r * 0.35f, d.argb(body, frozen && !thawing ? 230 : 255));
        // Two eyes that follow the player.
        float[] p = at(maze, tile, orb.player(), orb.playerProgress());
        float lx = p[0] - at[0];
        float ly = p[1] - cy;
        float len = (float) Math.hypot(lx, ly);
        float ox = len > 0.01f ? lx / len : 0;
        float oy = len > 0.01f ? ly / len : 0;
        float eye = r * 0.32f;
        for (int side = -1; side <= 1; side += 2) {
            float ex = at[0] + side * r * 0.42f;
            float ey = cy - r * 0.12f;
            d.circle(ex, ey, eye, d.argb(0xFFFFFF, 255));
            d.circle(ex + ox * eye * 0.45f, ey + oy * eye * 0.45f, eye * 0.5f, d.argb(0x101018, 255));
        }
    }

    private void player(GameDraw d, Box maze, float tile) {
        float[] at = at(maze, tile, orb.player(), orb.playerProgress());
        float r = tile * 0.4f;
        if (orb.dying() > 0) {
            // Shrinks away, ringed by a widening circle.
            float t = 1 - orb.dying() / OrbLogic.DEATH_TIME;
            d.circle(at[0], at[1], r * (1 + t * 2), d.argb(0xFFFFFF, (int) (120 * (1 - t))));
            if (t < 0.7f) {
                float shrink = 1 - t / 0.7f;
                d.circle(at[0], at[1], r * shrink, d.argb(0xFFFFFF, 255));
                d.circle(at[0], at[1], r * 0.55f * shrink, d.argb(d.accent(), 255));
            }
            return;
        }
        float pulse = 0.5f + 0.5f * (float) Math.sin(clock * 5);
        d.circle(at[0], at[1], r * (1.3f + pulse * 0.15f), d.argb(d.accent(), 45));
        d.circle(at[0], at[1], r, d.argb(0xFFFFFF, 255));
        d.circle(at[0], at[1], r * 0.55f, d.argb(d.accent(), 255));
        d.circle(at[0] - r * 0.3f, at[1] - r * 0.3f, r * 0.2f, d.argb(0xFFFFFF, 200));
    }

    /** A mover's centre, slid between its last tile and this one. */
    private static float[] at(Box maze, float tile, Mover m, float progress) {
        float x = m.fromX + (m.x - m.fromX) * progress;
        float y = m.fromY + (m.y - m.fromY) * progress;
        return new float[]{maze.x() + (x + 0.5f) * tile, maze.y() + (y + 0.5f) * tile};
    }
}
