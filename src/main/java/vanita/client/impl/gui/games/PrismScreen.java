package vanita.client.impl.gui.games;

import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.games.GameDraw.Box;
import vanita.client.impl.gui.games.PrismLogic.Block;
import vanita.client.impl.irc.IrcClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Prism Drop alone, or, while there is one, the online match against another player ({@link PrismOnline}): the same
 * pieces for both, full rows send the other grey rows, and their well shows small at the left.
 */
final class PrismScreen extends GameScreen {

    private static final String KEY = "prism";
    /** The four colours, then the grey of garbage ({@link PrismLogic#GARBAGE}). */
    private static final int[] COLOR = {0xFF5C7A, 0x4DC3FF, 0xFFD24D, 0x7DE07D, 0x8A8F99};
    private static final float PILL_H = 14;
    private static final float CHALLENGE_W = 60;
    /** Holding Down drops this many times faster. */
    private static final float SOFT_DROP = 8;
    /** Seconds between the rounds of a chain as they are shown, and how long a cleared block takes to fade. */
    private static final float ROUND_GAP = 0.18f;
    private static final float FADE = 0.35f;

    /** A cleared block, shown from {@code at} as it flashes away; the first of each round sounds it. */
    private static final class Fade {
        final Block block;
        final float at;
        final int round;
        final boolean first;
        boolean fired;

        Fade(Block block, float at, int round, boolean first) {
            this.block = block;
            this.at = at;
            this.round = round;
            this.first = first;
        }
    }

    private final GameScores scores;
    /** The game alone. */
    private final PrismLogic local = new PrismLogic(new Random());
    private final GameFx fx = new GameFx();
    private final ChallengePicker picker = new ChallengePicker("prism");
    private final OnlineHud hud = new OnlineHud();
    private final List<Fade> fades = new ArrayList<>();
    /** The well the landings are counted on: switching between the local and the online one starts them over. */
    private PrismLogic shown;
    private float sinceStep;
    private float clock;
    private float chainShown;
    private int chain;
    private float levelShown;
    private int pieces;
    private int level = 1;
    private boolean recorded;
    private boolean newBest;

    PrismScreen(GameScores scores) {
        this.scores = scores;
    }

    @Override
    String title() {
        return "Prism Drop";
    }

    @Override
    String blurb() {
        return "Clear rows and colour groups";
    }

    @Override
    String best(GameScores scores) {
        return "Best " + scores.best(KEY);
    }

    /** The online match while there is one, else null. */
    private static PrismOnline online() {
        return PrismOnline.current();
    }

    @Override
    String onlineGame() {
        return "prism";
    }

    @Override
    boolean pausable() {
        return online() == null;
    }

    /** The well shown: the match's (null until its seed comes), else the local one. */
    private PrismLogic prism() {
        PrismOnline match = online();
        return match != null ? match.prism() : local;
    }

    private boolean over() {
        PrismOnline match = online();
        return match != null ? match.ending() != OnlineMatch.Ending.NONE : local.over();
    }

    @Override
    void reset() {
        PrismOnline match = online();
        if (match != null) {
            // a match going on is not started over; an ended one gives way to the local game
            if (match.ending() == OnlineMatch.Ending.NONE) return;
            OnlineMatch.clear();
        }
        local.reset();
        fx.clear();
        fades.clear();
        shown = null;
        sinceStep = 0;
        chainShown = 0;
        levelShown = 0;
        pieces = 0;
        level = 1;
        recorded = false;
        newBest = false;
    }

    @Override
    void closed() {
        picker.hide();
        PrismOnline match = online();
        if (match == null) return;
        OnlineHud.close(match);
        reset();
    }

    @Override
    void left() {
        // the match drops on while the page is away: what landed meanwhile does not sound on return
        if (online() != null) shown = null;
    }

    @Override
    void update(float dt) {
        clock += dt;
        fx.update(dt);
        fades.removeIf(f -> clock > f.at + FADE);
        for (Fade f : fades) {
            if (f.fired || clock < f.at) continue;
            f.fired = true;
            fx.burst(f.block.x() + 0.5f, f.block.y() + 0.5f, 5, 6, COLOR[f.block.color() - 1], 0.3f, 0.5f, 8);
            if (f.first) GameSound.blip(1 + f.round * 0.25f);
        }
        chainShown = Math.max(0, chainShown - dt);
        levelShown = Math.max(0, levelShown - dt);
        // a new well (after a reset, or the guest's once its seed comes) is followed from here, before any key
        PrismLogic current = prism();
        if (current != null && current != shown) landed(current);
        boolean soft = held(InputConstants.KEY_DOWN) || held(InputConstants.KEY_S);
        PrismOnline match = online();
        if (match != null) {
            // the piece falls in the match's tick; this only lands it on screen
            if (soft && playable(match)) match.soft(System.currentTimeMillis());
            OnlineHud.pump();
            hud.sound(match);
            PrismLogic prism = match.prism();
            // the first frame back after the page was away (dt 0) takes in what landed meanwhile without a sound
            if (prism != null) {
                if (dt > 0) landed(prism);
                else quiet(prism);
            }
            return;
        }
        if (local.over()) {
            if (!recorded) {
                recorded = true;
                newBest = local.score() > 0 && scores.submit(KEY, local.score(), false);
                if (newBest) GameSound.win();
                else GameSound.lose();
            }
            return;
        }
        // the piece waits while a challenge is being picked
        if (picker.open()) return;
        float interval = local.interval() / (soft ? SOFT_DROP : 1);
        sinceStep += dt;
        while (sinceStep >= interval && !local.over()) {
            sinceStep -= interval;
            local.step();
            landed(local);
        }
    }

    /** The match takes keys: still going, and not held by a drop on either side. */
    private static boolean playable(PrismOnline match) {
        return match.ending() == OnlineMatch.Ending.NONE && !OnlineHud.held();
    }

    /** The well as it stands, taken in without a sound or a flash. */
    private void quiet(PrismLogic prism) {
        shown = prism;
        pieces = prism.pieces();
        level = prism.level();
    }

    /** After a piece lands: its thud, the rounds of clearing one after another, chains and a new level. */
    private void landed(PrismLogic prism) {
        if (prism != shown) {
            // another well: what landed before is not shown again
            quiet(prism);
            fades.clear();
            return;
        }
        if (prism.pieces() == pieces) return;
        pieces = prism.pieces();
        GameSound.place();
        List<List<Block>> clears = prism.clears();
        for (int round = 0; round < clears.size(); round++) {
            float at = clock + round * ROUND_GAP;
            List<Block> blocks = clears.get(round);
            for (int i = 0; i < blocks.size(); i++) fades.add(new Fade(blocks.get(i), at, round, i == 0));
        }
        if (!clears.isEmpty()) {
            fx.shake(Math.min(5, 1 + clears.size()));
            GameSound.shatter();
        }
        if (prism.lastChain() >= 2) {
            chain = prism.lastChain();
            chainShown = 1.2f + clears.size() * ROUND_GAP;
            GameSound.bonus();
        }
        if (prism.level() > level) {
            level = prism.level();
            levelShown = 1.6f;
            fx.flash(0xFFFFFF, 0.5f);
            GameSound.chime();
        }
    }

    @Override
    void keyPressed(int key) {
        if (over()) {
            if (key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN) reset();
            return;
        }
        PrismOnline match = online();
        // online, a held match (either side dropped) takes no move at all: the well stands as both last saw it
        if (match != null && !playable(match)) return;
        PrismLogic prism = prism();
        if (prism == null || picker.open()) return;
        switch (key) {
            case InputConstants.KEY_LEFT, InputConstants.KEY_A -> {
                if (prism.move(-1)) GameSound.tick();
            }
            case InputConstants.KEY_RIGHT, InputConstants.KEY_D -> {
                if (prism.move(1)) GameSound.tick();
            }
            case InputConstants.KEY_UP, InputConstants.KEY_W -> {
                prism.rotate();
                GameSound.click();
            }
            case InputConstants.KEY_E, InputConstants.KEY_Q -> {
                prism.cycleColors();
                GameSound.click();
            }
            case InputConstants.KEY_C -> {
                if (prism.hold()) GameSound.blip(1.2f);
            }
            case InputConstants.KEY_SPACE -> {
                for (Block b : prism.ghost()) fx.burst(b.x() + 0.5f, b.y() + 1, 3, 4, COLOR[b.color() - 1], 0.25f, 0.3f);
                // online the landing goes out on the match's next tick
                if (match != null) {
                    match.drop();
                } else {
                    local.drop();
                    sinceStep = 0;
                }
                fx.shake(1.5f);
                landed(prism);
            }
            default -> {
            }
        }
    }

    @Override
    void mouseClicked(double x, double y, int button) {
        // the picker's own buttons already took the click (GamesPage runs the drawn buttons first)
        if (picker.open()) return;
        if (over() && button == InputConstants.MOUSE_BUTTON_LEFT) reset();
    }

    @Override
    String status() {
        PrismOnline match = online();
        if (match != null) {
            PrismLogic prism = match.prism();
            String line;
            // this side dropped: keys do nothing until it is back, so say why
            if (!IrcClient.INSTANCE.connected()) line = "Reconnecting...";
            else if (prism == null) line = "Waiting for the seed";
            else line = "Score " + prism.score() + "   Level " + prism.level();
            return OnlineHud.status(match, line);
        }
        return "Score " + local.score() + "   Level " + local.level() + "   Best " + scores.best(KEY);
    }

    @Override
    void render(GameDraw d, Box area) {
        PrismOnline match = online();
        // a match that starts while the picker is up takes the well
        if (match != null) picker.hide();
        if (match != null) {
            OnlineHud.bar(d, new Box(area.x(), area.y(), area.w(), PILL_H), match);
        } else {
            d.button(new Box(area.x() + (area.w() - CHALLENGE_W) / 2, area.y(), CHALLENGE_W, PILL_H), "Challenge", picker.open(), () -> {
                if (picker.open()) picker.hide();
                else picker.show();
                GameSound.click();
            });
        }
        Box space = new Box(area.x(), area.y() + PILL_H + 6, area.w(), area.h() - PILL_H - 6);
        float cell = (float) Math.floor(Math.min(space.h() / PrismLogic.H, (space.w() - 150) / PrismLogic.W));
        float w = cell * PrismLogic.W;
        float h = cell * PrismLogic.H;
        Box frame = new Box(space.x() + (space.w() - w) / 2, space.y() + (space.h() - h) / 2, w, h);
        d.card(frame.inset(-2));
        PrismLogic prism = prism();
        if (prism == null) {
            d.centered("Waiting for the seed", frame.x() + frame.w() / 2, frame.y() + frame.h() / 2 - d.fontH() / 2f, d.muted());
            if (match != null) OnlineHud.banner(d, frame, match);
            return;
        }
        Box well = fx.shaken(frame);
        for (int x = 1; x < PrismLogic.W; x++) {
            float lx = well.x() + x * cell;
            d.rect(lx - 0.25f, well.y(), lx + 0.25f, well.bottom(), d.argb(0xFFFFFF, 14));
        }
        // The top rows warn red when the stack gets near them.
        if (danger(prism)) {
            float pulse = 0.5f + 0.5f * (float) Math.sin(clock * 6);
            d.rect(well.x(), well.y(), well.right(), well.y() + cell * 3, d.argb(0xFF3030, (int) (20 + 30 * pulse)));
        }
        for (int y = 0; y < PrismLogic.H; y++) {
            for (int x = 0; x < PrismLogic.W; x++) {
                int c = prism.at(x, y);
                if (c != 0) block(d, well.x() + x * cell, well.y() + y * cell, cell, c, 255, true);
            }
        }
        // Once over only the well is drawn: after garbage pushes the stack out, the piece that just landed is still
        // the current one.
        if (!prism.over() && !over()) {
            for (Block b : prism.ghost()) {
                if (b.y() >= 0) block(d, well.x() + b.x() * cell, well.y() + b.y() * cell, cell, b.color(), 60, false);
            }
            for (Block b : prism.piece()) {
                if (b.y() >= 0) block(d, well.x() + b.x() * cell, well.y() + b.y() * cell, cell, b.color(), 255, true);
            }
        }
        fades(d, well, cell);
        fx.render(d, well, cell);
        if (match != null) incoming(d, frame, cell, prism.garbageIn());
        float small = Math.max(4, cell * 0.7f);
        // The next piece to the right of the well, and the held one to the left.
        float nx = frame.right() + 10;
        d.write("Next", nx, frame.y(), d.muted());
        preview(d, prism.next(), nx, frame.y() + 14, small, 255);
        float hx = frame.x() - 10 - 4 * small;
        d.write("Hold", hx, frame.y(), d.muted());
        preview(d, prism.held(), hx, frame.y() + 14, small, prism.canHold() ? 255 : 90);
        float ly = frame.y() + 18 + 4 * small;
        if (match != null) theirs(d, space, frame, ly, small, match);
        d.write("Level " + prism.level(), nx, ly, d.text());
        float progress = (prism.cleared() % PrismLogic.LEVEL_BLOCKS) / (float) PrismLogic.LEVEL_BLOCKS;
        d.rect(nx, ly + d.fontH() + 2, nx + 50, ly + d.fontH() + 4, d.argb(0xFFFFFF, 30));
        d.rect(nx, ly + d.fontH() + 2, nx + 50 * progress, ly + d.fontH() + 4, d.argb(d.accent(), 255));
        float hy = ly + d.fontH() + 12;
        String[] help = {"A/D move", "W turn", "E colours", "C hold", "Space drop"};
        for (int i = 0; i < help.length; i++) d.write(help[i], nx, hy + i * 10, d.muted());
        if (chainShown > 0) {
            d.centered("Chain x" + chain + "!", frame.x() + frame.w() / 2, frame.y() + frame.h() / 3, d.argb(d.accent(), (int) (255 * Math.min(1, chainShown))));
        }
        if (levelShown > 0) {
            d.centered("Level " + level, frame.x() + frame.w() / 2, frame.y() + frame.h() / 3 + 14, d.argb(0xFFFFFF, (int) (255 * Math.min(1, levelShown))));
        }
        if (match != null) {
            OnlineHud.banner(d, frame, match);
        } else if (local.over()) {
            d.banner(frame, newBest ? "New best: " + local.score() : "Score " + local.score(), "Click or Space");
        }
        if (picker.open() && !d.preview()) picker.render(d, space);
    }

    /** The garbage on its way in: a red bar up the left side of the well, one cell per row. */
    private static void incoming(GameDraw d, Box frame, float cell, int rows) {
        if (rows <= 0) return;
        float top = frame.bottom() - Math.min(PrismLogic.H, rows) * cell;
        d.rect(frame.x() - 5, top, frame.x() - 3, frame.bottom(), d.argb(0xFF3030, 220));
    }

    /** The opponent's well as they last sent it, small, under Hold: filled cells only. */
    private static void theirs(GameDraw d, Box space, Box frame, float y, float small, PrismOnline match) {
        float mini = Math.max(2, Math.min(small * 0.6f, (frame.x() - space.x() - 12) / PrismLogic.W));
        float w = mini * PrismLogic.W;
        float h = mini * PrismLogic.H;
        float x = frame.x() - 10 - w;
        d.write(match.opponent(), x, y, d.muted());
        float top = y + d.fontH() + 2;
        d.rect(x - 1, top - 1, x + w + 1, top + h + 1, d.argb(0x000000, 90));
        int[] rows = match.theirWell();
        for (int row = 0; row < PrismLogic.H; row++) {
            for (int col = 0; col < PrismLogic.W; col++) {
                if ((rows[row] & (1 << col)) == 0) continue;
                float cx = x + col * mini;
                float cy = top + row * mini;
                d.rect(cx + 0.25f, cy + 0.25f, cx + mini - 0.25f, cy + mini - 0.25f, d.argb(0xC9D1DC, 200));
            }
        }
    }

    private static boolean danger(PrismLogic prism) {
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < PrismLogic.W; x++) if (prism.at(x, y) != 0) return true;
        }
        return false;
    }

    /** Cleared blocks flash white and shrink away, round by round, bursting as each round goes. */
    private void fades(GameDraw d, Box well, float cell) {
        for (Fade f : fades) {
            Block b = f.block;
            float t = (clock - f.at) / FADE;
            if (t < 0) {
                // Not its round yet: still shown where it was.
                block(d, well.x() + b.x() * cell, well.y() + b.y() * cell, cell, b.color(), 255, true);
                continue;
            }
            float size = cell * (1 - t);
            float x = well.x() + b.x() * cell + (cell - size) / 2;
            float y = well.y() + b.y() * cell + (cell - size) / 2;
            int color = SnakeScreen.mix(COLOR[b.color() - 1], 0xFFFFFF, Math.min(1, t * 3));
            d.round(x, y, x + size, y + size, size / 5, d.argb(color, (int) (255 * (1 - t))));
        }
    }

    private static void preview(GameDraw d, List<Block> blocks, float x, float y, float size, int opacity) {
        for (Block b : blocks) block(d, x + (b.x() + 1) * size, y + (b.y() + 1) * size, size, b.color(), opacity, false);
    }

    private static void block(GameDraw d, float x, float y, float size, int color, int opacity, boolean glow) {
        int rgb = COLOR[color - 1];
        if (glow) d.round(x - size * 0.12f, y - size * 0.12f, x + size * 1.12f, y + size * 1.12f, size / 3, d.argb(rgb, opacity / 8));
        d.round(x + 0.5f, y + 0.5f, x + size - 0.5f, y + size - 0.5f, size / 5, d.argb(rgb, opacity));
        // Shaded along the bottom, lit along the top.
        d.rect(x + size * 0.15f, y + size * 0.72f, x + size * 0.85f, y + size - 1, d.argb(0x000000, opacity / 5));
        d.rect(x + size * 0.25f, y + size * 0.2f, x + size * 0.45f, y + size * 0.3f, d.argb(0xFFFFFF, opacity / 3));
    }
}
