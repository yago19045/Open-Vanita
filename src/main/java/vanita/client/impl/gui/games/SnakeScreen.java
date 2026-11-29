package vanita.client.impl.gui.games;

import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.games.GameDraw.Box;
import vanita.client.impl.gui.games.SnakeLogic.Cell;
import vanita.client.impl.gui.games.SnakeLogic.Dir;

import java.util.List;
import java.util.Random;

final class SnakeScreen extends GameScreen {

    private static final int COLUMNS = 24;
    private static final int ROWS = 16;
    private static final String KEY = "snake";

    private final GameScores scores;
    private final SnakeLogic snake = new SnakeLogic(COLUMNS, ROWS, new Random());
    private final GameFx fx = new GameFx();
    /** Seconds since the screen began, for pulsing. */
    private float clock;
    /** The accent at the last frame, for effects started outside drawing. */
    private int accent = 0xFFFFFF;
    private float sinceStep;
    private boolean recorded;
    private boolean newBest;

    SnakeScreen(GameScores scores) {
        this.scores = scores;
    }

    @Override
    String title() {
        return "Snake";
    }

    @Override
    String blurb() {
        return "Eat, grow, don't bite yourself";
    }

    @Override
    String best(GameScores scores) {
        return "Best " + scores.best(KEY);
    }

    @Override
    void reset() {
        snake.reset();
        fx.clear();
        sinceStep = 0;
        recorded = false;
        newBest = false;
    }

    /** Seconds per step: quicker as it grows. */
    private float interval() {
        return Math.max(0.055f, 0.13f - (snake.body().size() - 3) * 0.0025f);
    }

    @Override
    void update(float dt) {
        clock += dt;
        fx.update(dt);
        if (snake.over()) {
            if (!recorded) {
                recorded = true;
                newBest = snake.score() > 0 && scores.submit(KEY, snake.score(), false);
            }
            return;
        }
        sinceStep += dt;
        while (sinceStep >= interval() && !snake.over()) {
            sinceStep -= interval();
            Cell food = snake.food();
            Cell bonus = snake.bonus();
            snake.step();
            effects(food, bonus);
        }
    }

    private void effects(Cell food, Cell bonus) {
        Cell head = snake.body().get(0);
        float hx = head.x() + 0.5f;
        float hy = head.y() + 0.5f;
        switch (snake.event()) {
            case ATE -> {
                fx.burst(food.x() + 0.5f, food.y() + 0.5f, 12, 6, 0xFF4D5E, 0.35f, 0.5f);
                fx.text("+1", hx, hy - 0.6f, 0xFFFFFF);
                GameSound.blip(1.0f + Math.min(0.8f, snake.score() * 0.02f));
            }
            case BONUS -> {
                fx.burst(bonus.x() + 0.5f, bonus.y() + 0.5f, 26, 9, 0xFFD24D, 0.45f, 0.7f);
                fx.text("+" + SnakeLogic.BONUS_POINTS, hx, hy - 0.6f, 0xFFD24D);
                fx.flash(0xFFD24D, 0.4f);
                GameSound.bonus();
            }
            case BONUS_GONE -> fx.burst(bonus.x() + 0.5f, bonus.y() + 0.5f, 8, 3, 0x806A30, 0.3f, 0.4f);
            case DIED -> {
                fx.burst(hx, hy, 30, 10, accent, 0.45f, 0.8f);
                fx.shake(4);
                fx.flash(0xFF3030, 0.8f);
                GameSound.lose();
            }
            default -> {
            }
        }
    }

    @Override
    void keyPressed(int key) {
        switch (key) {
            case InputConstants.KEY_UP, InputConstants.KEY_W -> snake.turn(Dir.UP);
            case InputConstants.KEY_DOWN, InputConstants.KEY_S -> snake.turn(Dir.DOWN);
            case InputConstants.KEY_LEFT, InputConstants.KEY_A -> snake.turn(Dir.LEFT);
            case InputConstants.KEY_RIGHT, InputConstants.KEY_D -> snake.turn(Dir.RIGHT);
            case InputConstants.KEY_SPACE, InputConstants.KEY_RETURN -> {
                if (snake.over()) reset();
            }
            default -> {
            }
        }
    }

    @Override
    void mouseClicked(double x, double y, int button) {
        if (snake.over() && button == InputConstants.MOUSE_BUTTON_LEFT) reset();
    }

    @Override
    String status() {
        return "Score " + snake.score() + "   Best " + scores.best(KEY);
    }

    @Override
    void render(GameDraw d, Box area) {
        accent = d.accent();
        Box board = area.fit(COLUMNS / (float) ROWS);
        float cell = (float) Math.floor(Math.min(board.w() / COLUMNS, board.h() / ROWS));
        float w = cell * COLUMNS;
        float h = cell * ROWS;
        board = fx.shaken(new Box(board.x() + (board.w() - w) / 2, board.y() + (board.h() - h) / 2, w, h));
        d.card(board.inset(-2));
        // A faint checkerboard so the grid reads.
        for (int y = 0; y < ROWS; y++) {
            for (int x = (y & 1); x < COLUMNS; x += 2) {
                float px = board.x() + x * cell;
                float py = board.y() + y * cell;
                d.rect(px, py, px + cell, py + cell, d.argb(0xFFFFFF, 10));
            }
        }
        Cell food = snake.food();
        if (food != null) {
            float px = board.x() + food.x() * cell + cell / 2;
            float py = board.y() + food.y() * cell + cell / 2;
            float r = cell * (0.36f + 0.05f * (float) Math.sin(clock * 6));
            d.circle(px, py, r + cell * 0.12f, d.argb(0xFF4D5E, 50));
            d.circle(px, py, r, d.argb(0xFF4D5E, 255));
            d.circle(px - r * 0.35f, py - r * 0.35f, r * 0.3f, d.argb(0xFFFFFF, 140));
            d.rect(px - 0.5f, py - r - cell * 0.15f, px + 0.5f, py - r + 1, d.argb(0x5FD35F, 255));
        }
        Cell bonus = snake.bonus();
        // The golden fruit blinks in its last steps.
        if (bonus != null && (snake.bonusLeft() > 12 || (int) (clock * 8) % 2 == 0)) {
            float px = board.x() + bonus.x() * cell + cell / 2;
            float py = board.y() + bonus.y() * cell + cell / 2;
            float r = cell * 0.42f;
            for (int i = 0; i < 4; i++) {
                double a = clock * 3 + i * Math.PI / 2;
                d.line(px, py, px + (float) Math.cos(a) * r * 1.5f, py + (float) Math.sin(a) * r * 1.5f, 1, d.argb(0xFFD24D, 120));
            }
            d.circle(px, py, r, d.argb(0xFFD24D, 255));
            d.circle(px - r * 0.3f, py - r * 0.3f, r * 0.3f, d.argb(0xFFFFFF, 170));
        }

        List<Cell> body = snake.body();
        int color = snake.over() && !snake.won() ? 0x777780 : accent;
        float inset = cell * 0.12f;
        for (int i = body.size() - 1; i >= 0; i--) {
            Cell c = body.get(i);
            float px = board.x() + c.x() * cell;
            float py = board.y() + c.y() * cell;
            // Darker towards the tail, and joined to the segment ahead so the body reads as one.
            int shade = mix(color, 0x000000, Math.min(0.55f, i * 0.025f));
            if (i > 0) {
                Cell ahead = body.get(i - 1);
                float ax = board.x() + ahead.x() * cell;
                float ay = board.y() + ahead.y() * cell;
                d.rect(Math.min(px, ax) + inset, Math.min(py, ay) + inset, Math.max(px, ax) + cell - inset, Math.max(py, ay) + cell - inset, d.argb(shade, 255));
            }
            float round = i == 0 ? cell * 0.4f : cell * 0.3f;
            d.round(px + inset * 0.5f, py + inset * 0.5f, px + cell - inset * 0.5f, py + cell - inset * 0.5f, round,
                    d.argb(i == 0 ? mix(color, 0xFFFFFF, 0.25f) : shade, 255));
        }
        if (!body.isEmpty()) eyes(d, board, cell, body.get(0));

        fx.render(d, board, cell);
        if (snake.over()) {
            String title = snake.won() ? "You filled the board!" : newBest ? "New best: " + snake.score() : "Game over - " + snake.score();
            d.banner(board, title, "Click or Space to play again");
        }
    }

    private void eyes(GameDraw d, Box board, float cell, Cell head) {
        float cx = board.x() + head.x() * cell + cell / 2;
        float cy = board.y() + head.y() * cell + cell / 2;
        float fx = 0;
        float fy = 0;
        switch (snake.dir()) {
            case UP -> fy = -1;
            case DOWN -> fy = 1;
            case LEFT -> fx = -1;
            default -> fx = 1;
        }
        // Two eyes side by side across the heading, a little forward, with pupils looking ahead.
        float side = cell * 0.2f;
        float ahead = cell * 0.12f;
        float r = Math.max(1, cell * 0.13f);
        boolean dead = snake.over() && !snake.won();
        for (int s = -1; s <= 1; s += 2) {
            float ex = cx + fx * ahead - fy * side * s;
            float ey = cy + fy * ahead + fx * side * s;
            d.circle(ex, ey, r, d.argb(0xFFFFFF, 255));
            if (dead) {
                float t = Math.max(0.6f, r * 0.4f);
                d.line(ex - r * 0.7f, ey - r * 0.7f, ex + r * 0.7f, ey + r * 0.7f, t, d.argb(0x111111, 255));
                d.line(ex - r * 0.7f, ey + r * 0.7f, ex + r * 0.7f, ey - r * 0.7f, t, d.argb(0x111111, 255));
            } else {
                d.circle(ex + fx * r * 0.4f, ey + fy * r * 0.4f, r * 0.55f, d.argb(0x111111, 255));
            }
        }
    }

    /** {@code a} towards {@code b} by {@code t} (0-1), per channel. */
    static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }
}
