package vanita.client.impl.gui.games;

import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.games.GameDraw.Box;
import vanita.client.impl.gui.games.MinesLogic.Difficulty;

import java.util.Arrays;
import java.util.Locale;
import java.util.Random;

final class MinesScreen extends GameScreen {

    /** The usual colours for 1 to 8, brightened for a dark background. */
    private static final int[] NUMBER = {0x5AA9FF, 0x5FD35F, 0xFF6B6B, 0xB48CFF, 0xFFB84D, 0x4DD9D9, 0xEEEEEE, 0x999999};
    private static final float PILL_H = 14;
    /** Seconds between rings of a clearing as it ripples out, and between mines of the chain. */
    private static final float RIPPLE = 0.025f;
    private static final float CHAIN = 0.07f;
    /** How long a cell takes to open. */
    private static final float OPENING = 0.12f;

    private final GameScores scores;
    private final MinesLogic mines = new MinesLogic(Difficulty.EASY, new Random());
    private final GameFx fx = new GameFx();
    private final Random random = new Random();
    /** Where the board was drawn last, for clicks. */
    private Box board;
    private float cell;
    private float clock;
    /** When each open cell starts to show, so clearings ripple out; NaN until it is seen open. */
    private float[] shownAt;
    /** Mines whose blast has been drawn. */
    private boolean[] blasted;
    private float lastBlastSound;
    private boolean recorded;
    private boolean newBest;

    MinesScreen(GameScores scores) {
        this.scores = scores;
    }

    private static String key(Difficulty difficulty) {
        return "mines." + difficulty.name().toLowerCase(Locale.ROOT);
    }

    @Override
    String title() {
        return "MineSweeper";
    }

    @Override
    String blurb() {
        return "Clear the field without a bang";
    }

    @Override
    String best(GameScores scores) {
        String key = key(Difficulty.EASY);
        return scores.has(key) ? "Easy best " + scores.best(key) + "s" : "No best yet";
    }

    @Override
    boolean realtime() {
        return false;
    }

    @Override
    void reset() {
        start(mines.difficulty());
    }

    private void start(Difficulty difficulty) {
        mines.reset(difficulty);
        fx.clear();
        shownAt = null;
        blasted = null;
        recorded = false;
        newBest = false;
    }

    @Override
    void update(float dt) {
        clock += dt;
        fx.update(dt);
        mines.tick(dt);
        if (mines.won() && !recorded) {
            recorded = true;
            newBest = scores.submit(key(mines.difficulty()), seconds(), true);
            GameSound.win();
            for (int i = 0; i < 6; i++) {
                fx.burst(random.nextFloat() * mines.width(), random.nextFloat() * mines.height(), 18, 8,
                        NUMBER[random.nextInt(NUMBER.length)], 0.35f, 1.1f, 6);
            }
        }
    }

    private int seconds() {
        return (int) Math.ceil(mines.elapsed());
    }

    @Override
    void keyPressed(int key) {
        if ((key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN) && mines.over()) reset();
    }

    @Override
    void mouseClicked(double x, double y, int button) {
        if (board == null || !board.contains(x, y)) return;
        if (mines.over()) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) reset();
            return;
        }
        int cx = (int) ((x - board.x()) / cell);
        int cy = (int) ((y - board.y()) / cell);
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            mines.reveal(cx, cy);
            if (!mines.over()) GameSound.tick();
        } else if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            mines.toggleFlag(cx, cy);
            GameSound.place();
        }
    }

    @Override
    String status() {
        String key = key(mines.difficulty());
        String best = scores.has(key) ? "   Best " + scores.best(key) + "s" : "";
        return "Mines " + mines.minesLeft() + "   Time " + seconds() + "s" + best;
    }

    @Override
    void render(GameDraw d, Box area) {
        Difficulty[] all = Difficulty.values();
        float pillW = 54;
        float pillsX = area.x() + (area.w() - all.length * pillW - (all.length - 1) * 4) / 2;
        for (int i = 0; i < all.length; i++) {
            Difficulty difficulty = all[i];
            String name = difficulty.name().charAt(0) + difficulty.name().substring(1).toLowerCase(Locale.ROOT);
            d.button(new Box(pillsX + i * (pillW + 4), area.y(), pillW, PILL_H), name, mines.difficulty() == difficulty, () -> start(difficulty));
        }

        Box space = new Box(area.x(), area.y() + PILL_H + 6, area.w(), area.h() - PILL_H - 6);
        int w = mines.width();
        int h = mines.height();
        cell = (float) Math.floor(Math.min(space.w() / w, space.h() / h));
        board = new Box(space.x() + (space.w() - cell * w) / 2, space.y() + (space.h() - cell * h) / 2, cell * w, cell * h);
        if (shownAt == null || shownAt.length != w * h) {
            shownAt = new float[w * h];
            Arrays.fill(shownAt, Float.NaN);
            blasted = new boolean[w * h];
        }
        Box drawn = fx.shaken(board);
        d.card(drawn.inset(-2));
        float textY = (cell - d.fontH()) / 2 + 1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float px = drawn.x() + x * cell;
                float py = drawn.y() + y * cell;
                Box tile = new Box(px + 0.5f, py + 0.5f, cell - 1, cell - 1);
                int i = mines.index(x, y);
                float appear = 0;
                if (mines.isOpen(x, y)) {
                    if (Float.isNaN(shownAt[i])) {
                        boolean chained = mines.isMine(x, y) && !mines.exploded(x, y);
                        shownAt[i] = clock + (chained ? 0.25f + mines.depth(x, y) * CHAIN : mines.depth(x, y) * RIPPLE);
                    }
                    appear = Math.max(0, Math.min(1, (clock - shownAt[i]) / OPENING));
                }
                if (appear < 1) closed(d, tile, x, y, appear);
                if (appear <= 0) continue;
                // An opening cell grows out from its middle.
                Box open = tile.inset(tile.w() / 2 * (1 - appear));
                if (mines.isMine(x, y)) {
                    mine(d, open, x, y, i);
                    continue;
                }
                d.rect(open.x(), open.y(), open.right(), open.bottom(), d.argb(0x000000, 90));
                int n = mines.around(x, y);
                if (n > 0 && appear >= 1) d.centered(String.valueOf(n), px + cell / 2, py + textY, d.argb(NUMBER[n - 1], 255));
            }
        }
        fx.render(d, drawn, cell);
        if (mines.over() && (mines.won() || clock > lastChain() + 0.3f)) {
            String title = mines.won() ? newBest ? "New best: " + seconds() + "s" : "Cleared in " + seconds() + "s" : "Boom!";
            d.banner(board, title, "Click or Space to play again");
        } else if (!mines.started()) {
            d.centered("Left click opens, right click flags (twice for ?)", board.x() + board.w() / 2, board.bottom() + 5, d.muted());
        }
    }

    /** When the last mine of the chain goes off, so the banner waits for it. */
    private float lastChain() {
        float last = 0;
        for (float at : shownAt) if (!Float.isNaN(at)) last = Math.max(last, at);
        return last;
    }

    /** A raised tile: lit along the top and left, shaded along the bottom and right. */
    private void closed(GameDraw d, Box tile, int x, int y, float appear) {
        boolean hover = !mines.over() && appear == 0 && d.hover(tile);
        int base = hover ? SnakeScreen.mix(0x3A3A44, d.accent(), 0.45f) : 0x3A3A44;
        d.rect(tile.x(), tile.y(), tile.right(), tile.bottom(), d.argb(base, 235));
        float edge = Math.max(1, cell * 0.08f);
        d.rect(tile.x(), tile.y(), tile.right(), tile.y() + edge, d.argb(0xFFFFFF, 45));
        d.rect(tile.x(), tile.y() + edge, tile.x() + edge, tile.bottom(), d.argb(0xFFFFFF, 30));
        d.rect(tile.x() + edge, tile.bottom() - edge, tile.right(), tile.bottom(), d.argb(0x000000, 80));
        d.rect(tile.right() - edge, tile.y() + edge, tile.right(), tile.bottom() - edge, d.argb(0x000000, 60));
        if (mines.isFlag(x, y)) flag(d, tile);
        else if (mines.isQuestion(x, y)) {
            d.centered("?", tile.x() + tile.w() / 2, tile.y() + (tile.h() - d.fontH()) / 2 + 1, d.argb(0xFFD24D, 255));
        }
    }

    private void mine(GameDraw d, Box open, int x, int y, int i) {
        boolean exploded = mines.exploded(x, y);
        d.rect(open.x(), open.y(), open.right(), open.bottom(), d.argb(exploded ? 0xD03030 : 0x2A1A1A, 230));
        float r = open.w() * 0.25f;
        float mx = open.x() + open.w() / 2;
        float my = open.y() + open.h() / 2;
        for (int k = 0; k < 4; k++) {
            double a = k * Math.PI / 4;
            float sx = (float) Math.cos(a) * r * 1.5f;
            float sy = (float) Math.sin(a) * r * 1.5f;
            d.line(mx - sx, my - sy, mx + sx, my + sy, Math.max(0.6f, r * 0.3f), d.argb(0x111111, 255));
        }
        d.circle(mx, my, r, d.argb(0x111111, 255));
        d.circle(mx - r * 0.35f, my - r * 0.35f, r * 0.3f, d.argb(0xFFFFFF, 160));
        if (blasted[i] || mines.won()) return;
        blasted[i] = true;
        fx.burst(x + 0.5f, y + 0.5f, exploded ? 30 : 12, exploded ? 9 : 5, exploded ? 0xFF8A3D : 0xFFB04D, 0.4f, 0.6f);
        if (exploded) {
            fx.shake(5);
            fx.flash(0xFF3030, 0.8f);
            GameSound.boom();
        } else if (clock - lastBlastSound > 0.06f) {
            lastBlastSound = clock;
            GameSound.pop();
        }
    }

    private static void flag(GameDraw d, Box tile) {
        float cx = tile.x() + tile.w() / 2;
        float top = tile.y() + tile.h() * 0.2f;
        float bottom = tile.y() + tile.h() * 0.8f;
        d.rect(cx - tile.w() * 0.2f, bottom - 1, cx + tile.w() * 0.2f, bottom, d.argb(0xDDDDDD, 230));
        d.rect(cx - 0.5f, top, cx + 0.5f, bottom, d.argb(0xFFFFFF, 230));
        d.rect(cx + 0.5f, top, cx + tile.w() * 0.3f, top + tile.h() * 0.25f, d.argb(0xFF4D5E, 255));
    }
}
