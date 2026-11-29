package vanita.client.impl.gui.games;

import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.games.GameDraw.Box;
import vanita.client.impl.gui.games.StarlineLogic.Enemy;
import vanita.client.impl.gui.games.StarlineLogic.Kind;
import vanita.client.impl.gui.games.StarlineLogic.Perk;
import vanita.client.impl.gui.games.StarlineLogic.Pickup;
import vanita.client.impl.gui.games.StarlineLogic.Shot;

import java.util.Random;

final class StarlineScreen extends GameScreen {

    private static final String KEY = "starline";
    /** Three layers of stars, far to near: each faster, bigger, brighter, and shifted more as the ship moves. */
    private static final int LAYERS = 3;
    private static final int STARS = 30;
    private static final float[] LAYER_SPEED = {10, 24, 55};
    private static final float[] LAYER_SHIFT = {0.03f, 0.08f, 0.16f};
    private static final float BOSS_WARNING = 2.5f;
    private static final float BLAST = 0.5f;

    private final GameScores scores;
    private final StarlineLogic game = new StarlineLogic(new Random());
    private final GameFx fx = new GameFx();
    private final Random random = new Random();
    private final float[][] starX = new float[LAYERS][STARS];
    private final float[][] starY = new float[LAYERS][STARS];
    private float clock;
    private float lastHitSound;
    private float bossWarning;
    /** Time since the last bomb went off, for its shock ring; past {@link #BLAST} when there is none. */
    private float blast = BLAST;
    private float blastX;
    private float blastY;
    private boolean recorded;
    private boolean newBest;

    StarlineScreen(GameScores scores) {
        this.scores = scores;
        for (int l = 0; l < LAYERS; l++) {
            for (int i = 0; i < STARS; i++) {
                starX[l][i] = random.nextFloat() * StarlineLogic.W;
                starY[l][i] = random.nextFloat() * StarlineLogic.H;
            }
        }
    }

    @Override
    String title() {
        return "Starline";
    }

    @Override
    String blurb() {
        return "Hold the line against the waves";
    }

    @Override
    String best(GameScores scores) {
        return "Best " + scores.best(KEY);
    }

    @Override
    void reset() {
        game.reset();
        fx.clear();
        bossWarning = 0;
        blast = BLAST;
        recorded = false;
        newBest = false;
    }

    @Override
    void update(float dt) {
        clock += dt;
        fx.update(dt);
        bossWarning = Math.max(0, bossWarning - dt);
        blast += dt;
        for (int l = 0; l < LAYERS; l++) {
            for (int i = 0; i < STARS; i++) {
                starY[l][i] += LAYER_SPEED[l] * dt;
                if (starY[l][i] > StarlineLogic.H) {
                    starY[l][i] -= StarlineLogic.H;
                    starX[l][i] = random.nextFloat() * StarlineLogic.W;
                }
            }
        }
        if (game.over()) {
            if (!recorded) {
                recorded = true;
                newBest = game.score() > 0 && scores.submit(KEY, game.score(), false);
                if (newBest) GameSound.win();
            }
            return;
        }
        int dx = 0;
        int dy = 0;
        if (held(InputConstants.KEY_LEFT) || held(InputConstants.KEY_A)) dx--;
        if (held(InputConstants.KEY_RIGHT) || held(InputConstants.KEY_D)) dx++;
        if (held(InputConstants.KEY_UP) || held(InputConstants.KEY_W)) dy--;
        if (held(InputConstants.KEY_DOWN) || held(InputConstants.KEY_S)) dy++;
        game.update(dt, dx, dy, held(InputConstants.KEY_SPACE));
        // The exhaust, trailing down behind the ship.
        if (!game.over()) {
            fx.puff(game.shipX() + (random.nextFloat() - 0.5f) * 2, game.shipY() + StarlineLogic.SHIP_R + 1,
                    (random.nextFloat() - 0.5f) * 8, 30 + random.nextFloat() * 20, random.nextBoolean() ? 0xFFB347 : 0xFF6A3D, 1.1f, 0.25f);
        }
        effects();
    }

    private void effects() {
        explosions();
        if (game.happened(StarlineLogic.HIT) && clock - lastHitSound > 0.05f) {
            lastHitSound = clock;
            GameSound.hit(1.7f);
        }
        if (game.happened(StarlineLogic.HURT)) {
            fx.burst(game.shipX(), game.shipY(), 30, 60, 0xFFFFFF, 1.6f, 0.7f);
            fx.shake(5);
            fx.flash(0xFF3030, 0.7f);
            GameSound.lose();
        }
        if (game.happened(StarlineLogic.SHIELD_BREAK)) {
            fx.burst(game.shipX(), game.shipY(), 20, 50, 0x7FFF8A, 1.2f, 0.5f);
            fx.shake(2);
            GameSound.shatter();
        }
        if (game.happened(StarlineLogic.TWIN) || game.happened(StarlineLogic.SHIELD)) {
            fx.text(game.happened(StarlineLogic.TWIN) ? "Twin shot" : "Shield", game.shipX(), game.shipY() - 10, 0xFFFFFF);
            GameSound.pickup();
        }
        if (game.happened(StarlineLogic.WAVE)) {
            fx.text("Wave " + game.wave(), StarlineLogic.W / 2, StarlineLogic.H / 2, 0xFFFFFF);
            GameSound.bonus();
        }
        if (game.happened(StarlineLogic.BOSS)) {
            bossWarning = BOSS_WARNING;
            GameSound.bounce(0.5f);
        }
    }

    /** A burst for each enemy that went down, sized to it; the boss goes with a much bigger bang. */
    private void explosions() {
        for (Enemy e : game.killed()) {
            int color = color(e.kind);
            if (e.kind == Kind.BOSS) {
                for (int k = 0; k < 5; k++) {
                    fx.burst(e.x + (random.nextFloat() - 0.5f) * 24, e.y + (random.nextFloat() - 0.5f) * 14, 30, 80, k % 2 == 0 ? color : 0xFFD24D, 2, 1.1f);
                }
                fx.shake(8);
                fx.flash(0xFFFFFF, 0.9f);
                fx.text("+" + Kind.BOSS.points, e.x, e.y, 0xFFD24D);
                GameSound.boom();
                GameSound.win();
                continue;
            }
            fx.burst(e.x, e.y, (int) (e.kind.r * 3), e.kind.r * 9, color, 1.2f, 0.5f);
            fx.burst(e.x, e.y, 6, e.kind.r * 4, 0xFFFFFF, 0.8f, 0.3f);
            if (e.kind == Kind.TANK) fx.shake(2);
            GameSound.pop();
        }
    }

    @Override
    void keyPressed(int key) {
        if ((key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN) && game.over()) reset();
        if (key == InputConstants.KEY_B && game.bomb()) {
            blast = 0;
            blastX = game.shipX();
            blastY = game.shipY();
            fx.flash(0xFFFFFF, 0.8f);
            fx.shake(6);
            GameSound.boom();
            explosions();
        }
    }

    @Override
    void mouseClicked(double x, double y, int button) {
        if (game.over() && button == InputConstants.MOUSE_BUTTON_LEFT) reset();
    }

    @Override
    String status() {
        return "Wave " + game.wave() + "   Lives " + Math.max(0, game.lives()) + "   Bombs " + game.bombs() + "   Score " + game.score();
    }

    private static int color(Kind kind) {
        return switch (kind) {
            case DRIFTER -> 0xFF5C7A;
            case WEAVER -> 0xFFD24D;
            case TANK -> 0x9A6BFF;
            case BOSS -> 0xFF4DB8;
        };
    }

    @Override
    void render(GameDraw d, Box area) {
        Box frame = area.fit(StarlineLogic.W / StarlineLogic.H);
        float s = frame.w() / StarlineLogic.W;
        d.rect(frame.x(), frame.y(), frame.right(), frame.bottom(), d.argb(0x05050B, 230));
        d.outline(frame, d.argb(d.accent(), 160));
        Box field = fx.shaken(frame);
        stars(d, field, s);
        for (Pickup p : game.pickups()) pickup(d, field, s, p);
        for (Enemy e : game.enemies()) enemy(d, field, s, e);
        for (Shot shot : game.shots()) {
            float x = field.x() + shot.x * s;
            float y = field.y() + shot.y * s;
            if (shot.hostile) {
                d.circle(x, y, 2.2f * s, d.argb(0xFF6B4D, 60));
                d.circle(x, y, 1.3f * s, d.argb(0xFF6B4D, 255));
            } else {
                int c = game.twin() ? 0x66E0FF : 0xFFFFFF;
                d.rect(x - 1.1f * s, y - 3 * s, x + 1.1f * s, y + 3 * s, d.argb(c, 50));
                d.rect(x - 0.5f * s, y - 2.5f * s, x + 0.5f * s, y + 2.5f * s, d.argb(c, 255));
            }
        }
        if (blast < BLAST) {
            float t = blast / BLAST;
            float r = t * StarlineLogic.H * s;
            int alpha = (int) (200 * (1 - t));
            for (int k = 0; k < 24; k++) {
                double a = k * Math.PI / 12;
                double b = (k + 1) * Math.PI / 12;
                float bx = field.x() + blastX * s;
                float by = field.y() + blastY * s;
                d.line(bx + (float) Math.cos(a) * r, by + (float) Math.sin(a) * r, bx + (float) Math.cos(b) * r, by + (float) Math.sin(b) * r,
                        3 * s * (1 - t) + 0.5f, d.argb(0xFFFFFF, alpha));
            }
        }
        fx.render(d, field, s);
        if (!game.over() && (!game.safe() || (int) (clock * 10) % 2 == 0)) ship(d, field, s);
        bossBar(d, frame, s);
        for (int i = 0; i < game.bombs(); i++) {
            float bx = frame.x() + (5 + i * 7) * s;
            float by = frame.bottom() - 5 * s;
            d.circle(bx, by, 2.4f * s, d.argb(0xFF9A3D, 220));
            d.circle(bx, by, 1.2f * s, d.argb(0xFFE0A0, 255));
        }
        if (bossWarning > 0 && (int) (clock * 4) % 2 == 0) {
            d.centered("WARNING", frame.x() + frame.w() / 2, frame.y() + frame.h() * 0.4f, d.argb(0xFF4D5E, 255));
        }
        if (game.over()) {
            d.banner(frame, newBest ? "New best: " + game.score() : "Score " + game.score(), "Click or Space");
        }
    }

    private void stars(GameDraw d, Box field, float s) {
        float drift = game.shipX() - StarlineLogic.W / 2;
        for (int l = 0; l < LAYERS; l++) {
            float size = 0.3f + l * 0.25f;
            int alpha = 60 + l * 60;
            for (int i = 0; i < STARS; i++) {
                float x = starX[l][i] - drift * LAYER_SHIFT[l];
                x = ((x % StarlineLogic.W) + StarlineLogic.W) % StarlineLogic.W;
                float px = field.x() + x * s;
                float py = field.y() + starY[l][i] * s;
                // The nearest layer streaks.
                float length = l == LAYERS - 1 ? 2.2f : size;
                d.rect(px, py, px + size * s, py + length * s, d.argb(0xFFFFFF, alpha));
            }
        }
    }

    private static void pickup(GameDraw d, Box field, float s, Pickup p) {
        float x = field.x() + p.x * s;
        float y = field.y() + p.y * s;
        int color = p.perk == Perk.TWIN ? 0x66E0FF : 0x7FFF8A;
        d.circle(x, y, 4.2f * s, d.argb(color, 60));
        d.circle(x, y, 3 * s, d.argb(color, 255));
        d.centered(p.perk == Perk.TWIN ? "2" : "S", x, y - d.fontH() / 2f + 1, d.argb(0x05050B, 255));
    }

    private void ship(GameDraw d, Box field, float s) {
        float x = field.x() + game.shipX() * s;
        float y = field.y() + game.shipY() * s;
        float r = StarlineLogic.SHIP_R * s;
        int color = d.argb(d.accent(), 255);
        // Thruster flame, flickering.
        float flame = r * (0.8f + random.nextFloat() * 0.5f);
        d.line(x, y + r, x, y + r + flame, r * 0.7f, d.argb(0xFF8A3D, 200));
        d.line(x, y + r, x, y + r + flame * 0.6f, r * 0.35f, d.argb(0xFFE0A0, 255));
        d.line(x, y - r * 1.4f, x - r, y + r, 1.4f * s, color);
        d.line(x, y - r * 1.4f, x + r, y + r, 1.4f * s, color);
        d.line(x - r, y + r, x + r, y + r, 1.2f * s, color);
        d.circle(x, y, r * 0.35f, d.argb(0xFFFFFF, 255));
        if (game.shield()) {
            float pulse = 0.5f + 0.5f * (float) Math.sin(clock * 6);
            d.circle(x, y, r * 2.1f, d.argb(0x7FFF8A, (int) (30 + 25 * pulse)));
            for (int k = 0; k < 20; k++) {
                double a = k * Math.PI / 10 + clock;
                double b = (k + 1) * Math.PI / 10 + clock;
                d.line(x + (float) Math.cos(a) * r * 2.1f, y + (float) Math.sin(a) * r * 2.1f,
                        x + (float) Math.cos(b) * r * 2.1f, y + (float) Math.sin(b) * r * 2.1f, 0.6f * s, d.argb(0x7FFF8A, 200));
            }
        }
    }

    /** The boss's health along the top of the field. */
    private void bossBar(GameDraw d, Box frame, float s) {
        Enemy boss = game.boss();
        if (boss == null) return;
        float w = frame.w() * 0.6f;
        float x = frame.x() + (frame.w() - w) / 2;
        float y = frame.y() + 3 * s;
        d.rect(x, y, x + w, y + 2 * s, d.argb(0xFFFFFF, 40));
        d.rect(x, y, x + w * boss.hp() / boss.maxHp(), y + 2 * s, d.argb(color(Kind.BOSS), 255));
    }

    private void enemy(GameDraw d, Box field, float s, Enemy e) {
        float x = field.x() + e.x * s;
        float y = field.y() + e.y * s;
        float r = e.kind.r * s;
        boolean flash = e.hitFlash > 0;
        int base = flash ? 0xFFFFFF : color(e.kind);
        switch (e.kind) {
            case DRIFTER -> {
                int c = d.argb(base, 255);
                d.line(x - r, y, x, y + r, 1.2f * s, c);
                d.line(x, y + r, x + r, y, 1.2f * s, c);
                d.line(x + r, y, x, y - r, 1.2f * s, c);
                d.line(x, y - r, x - r, y, 1.2f * s, c);
                d.circle(x, y, r * 0.25f, c);
            }
            case WEAVER -> {
                d.circle(x, y, r * 1.3f, d.argb(base, 40));
                d.circle(x, y, r, d.argb(base, 255));
                d.circle(x, y, r * 0.55f, d.argb(0x05050B, 255));
            }
            case TANK -> {
                d.round(x - r, y - r, x + r, y + r, r * 0.3f, d.argb(base, 255));
                // Its health, as pips across the middle.
                for (int i = 0; i < e.kind.hp; i++) {
                    float px = x - r * 0.6f + i * r * 0.6f;
                    boolean left = i < e.hp();
                    d.rect(px - 0.7f * s, y - 0.7f * s, px + 0.7f * s, y + 0.7f * s, d.argb(left ? 0xFFFFFF : 0x302040, 255));
                }
            }
            case BOSS -> {
                float pulse = 0.5f + 0.5f * (float) Math.sin(clock * 4);
                d.circle(x, y, r * 1.4f, d.argb(base, (int) (30 + 30 * pulse)));
                // A wide hull with wings and a glowing core.
                d.round(x - r, y - r * 0.5f, x + r, y + r * 0.5f, r * 0.25f, d.argb(base, 255));
                d.line(x - r, y, x - r * 1.5f, y + r * 0.8f, 2 * s, d.argb(base, 255));
                d.line(x + r, y, x + r * 1.5f, y + r * 0.8f, 2 * s, d.argb(base, 255));
                d.round(x - r * 0.5f, y + r * 0.3f, x + r * 0.5f, y + r * 0.8f, r * 0.15f, d.argb(SnakeScreen.mix(base, 0x000000, 0.4f), 255));
                d.circle(x, y, r * 0.35f, d.argb(0x05050B, 255));
                d.circle(x, y, r * 0.22f, d.argb(0xFFFFFF, (int) (150 + 100 * pulse)));
            }
        }
    }
}
