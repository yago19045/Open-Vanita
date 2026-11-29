package vanita.client.impl.gui.games;

import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.games.GameDraw.Box;
import vanita.client.impl.gui.games.ShardLogic.Bolt;
import vanita.client.impl.gui.games.ShardLogic.Crystal;
import vanita.client.impl.gui.games.ShardLogic.Hunter;
import vanita.client.impl.gui.games.ShardLogic.Shard;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

final class ShardScreen extends GameScreen {

    private static final String KEY = "shard";
    private static final int[] TINTS = {0x7CF0E0, 0x6BB8FF, 0xB18CFF};
    private static final int HUNTER = 0xFF5C8A;
    private static final float SHIELD_GLOW = 0.4f;

    /** A spinning sliver of a broken crystal, drawn as a short line. */
    private static final class Fragment {
        float x;
        float y;
        final float vx;
        final float vy;
        float angle;
        final float spin;
        final float length;
        final int color;
        float life;
        final float maxLife;

        Fragment(float x, float y, float vx, float vy, float spin, float length, int color, float life) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.spin = spin;
            this.length = length;
            this.color = color;
            this.life = life;
            this.maxLife = life;
        }
    }

    private final GameScores scores;
    private final ShardLogic game = new ShardLogic(new Random());
    private final GameFx fx = new GameFx();
    private final Random random = new Random();
    private final List<Fragment> fragments = new ArrayList<>();
    private float clock;
    /** Seconds the shield bubble stays bright after a hit. */
    private float shieldGlow;
    private boolean recorded;
    private boolean newBest;

    ShardScreen(GameScores scores) {
        this.scores = scores;
    }

    @Override
    String title() {
        return "Shard Field";
    }

    @Override
    String blurb() {
        return "Break crystals, grab the shards";
    }

    @Override
    String best(GameScores scores) {
        return "Best " + scores.best(KEY);
    }

    @Override
    void reset() {
        game.reset();
        fx.clear();
        fragments.clear();
        shieldGlow = 0;
        recorded = false;
        newBest = false;
    }

    @Override
    void update(float dt) {
        clock += dt;
        fx.update(dt);
        shieldGlow = Math.max(0, shieldGlow - dt);
        for (Iterator<Fragment> it = fragments.iterator(); it.hasNext(); ) {
            Fragment f = it.next();
            f.life -= dt;
            if (f.life <= 0) {
                it.remove();
                continue;
            }
            f.x += f.vx * dt;
            f.y += f.vy * dt;
            f.angle += f.spin * dt;
        }
        if (game.over()) {
            if (!recorded) {
                recorded = true;
                newBest = game.score() > 0 && scores.submit(KEY, game.score(), false);
                if (newBest) GameSound.win();
            }
            return;
        }
        int turn = 0;
        if (held(InputConstants.KEY_LEFT) || held(InputConstants.KEY_A)) turn--;
        if (held(InputConstants.KEY_RIGHT) || held(InputConstants.KEY_D)) turn++;
        boolean thrust = held(InputConstants.KEY_UP) || held(InputConstants.KEY_W);
        int bolts = game.bolts().size();
        game.update(dt, turn, thrust, held(InputConstants.KEY_SPACE));
        if (game.bolts().size() > bolts) GameSound.blip(1.8f);
        if (thrust || game.dashing()) exhaust(game.dashing());
        effects();
    }

    /** Fire from the back of the ship, longer and hotter while dashing. */
    private void exhaust(boolean dash) {
        float a = game.angle();
        float bx = game.x() - (float) Math.cos(a) * ShardLogic.SHIP_R * 1.2f;
        float by = game.y() - (float) Math.sin(a) * ShardLogic.SHIP_R * 1.2f;
        for (int i = 0; i < (dash ? 3 : 1); i++) {
            float spread = (random.nextFloat() - 0.5f) * 0.6f;
            float speed = (dash ? 70 : 40) + random.nextFloat() * 20;
            int color = dash ? (random.nextBoolean() ? 0x9AF0FF : 0xFFFFFF) : (random.nextBoolean() ? 0xFFB04D : 0xFF6A3D);
            fx.puff(bx, by, -(float) Math.cos(a + spread) * speed, -(float) Math.sin(a + spread) * speed, color, dash ? 1.4f : 1.1f, 0.3f);
        }
    }

    private void effects() {
        for (Crystal c : game.broken()) {
            int tint = TINTS[c.size];
            int pieces = 4 + c.size * 3;
            for (int i = 0; i < pieces; i++) {
                double dir = random.nextDouble() * Math.PI * 2;
                float speed = 20 + random.nextFloat() * 40;
                fragments.add(new Fragment(c.x, c.y, (float) Math.cos(dir) * speed, (float) Math.sin(dir) * speed,
                        (random.nextFloat() - 0.5f) * 14, c.r() * (0.3f + random.nextFloat() * 0.4f), tint, 0.5f + random.nextFloat() * 0.4f));
            }
            fx.burst(c.x, c.y, 8, 30, 0xFFFFFF, 0.8f, 0.3f);
        }
        if (game.happened(ShardLogic.SPLIT)) GameSound.hit(1.2f);
        if (game.happened(ShardLogic.SHATTER)) GameSound.shatter();
        if (game.happened(ShardLogic.SHARD)) {
            fx.text("x" + game.multiplier(), game.x(), game.y() - 8, 0xFFE066);
            fx.burst(game.x(), game.y(), 10, 25, 0xFFE066, 0.9f, 0.4f);
            GameSound.pickup();
        }
        if (game.happened(ShardLogic.HURT)) {
            shieldGlow = SHIELD_GLOW;
            fx.shake(4);
            fx.flash(0xFF3030, 0.4f);
            GameSound.hit(0.6f);
        }
        if (game.happened(ShardLogic.HUNTER_HIT)) GameSound.hit(1.6f);
        for (Hunter h : game.downed()) {
            fx.burst(h.x, h.y, 26, 55, HUNTER, 1.4f, 0.6f);
            fx.burst(h.x, h.y, 8, 25, 0xFFFFFF, 1, 0.3f);
            fx.text("+" + ShardLogic.HUNTER_POINTS * game.multiplier(), h.x, h.y - 6, 0xFFFFFF);
            fx.shake(3);
            GameSound.boom();
        }
        if (game.happened(ShardLogic.WALL)) GameSound.bounce(0.8f);
        if (game.happened(ShardLogic.WAVE)) {
            fx.text("Wave " + game.wave(), ShardLogic.W / 2, ShardLogic.H / 2, 0xFFFFFF);
            if (!game.hunters().isEmpty()) fx.text("Hunters incoming", ShardLogic.W / 2, ShardLogic.H / 2 + 10, HUNTER);
            GameSound.bonus();
        }
        if (game.over()) {
            fx.burst(game.x(), game.y(), 40, 70, 0xFFFFFF, 1.6f, 0.8f);
            fx.shake(7);
            GameSound.lose();
        }
    }

    @Override
    void keyPressed(int key) {
        if ((key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN) && game.over()) reset();
        if ((key == InputConstants.KEY_LSHIFT || key == InputConstants.KEY_RSHIFT) && game.dash()) {
            fx.burst(game.x(), game.y(), 12, 40, 0x9AF0FF, 1, 0.35f);
            GameSound.bounce(1.6f);
        }
    }

    @Override
    void mouseClicked(double x, double y, int button) {
        if (game.over() && button == InputConstants.MOUSE_BUTTON_LEFT) reset();
    }

    @Override
    String status() {
        return "Wave " + game.wave() + "   x" + game.multiplier() + "   Score " + game.score();
    }

    @Override
    void render(GameDraw d, Box area) {
        Box frame = area.fit(ShardLogic.W / ShardLogic.H);
        float s = frame.w() / ShardLogic.W;
        d.rect(frame.x(), frame.y(), frame.right(), frame.bottom(), d.argb(0x070912, 230));
        // A faint grid, so movement reads against the floor.
        for (int gx = 20; gx < ShardLogic.W; gx += 20) {
            d.rect(frame.x() + gx * s, frame.y(), frame.x() + gx * s + 0.3f * s, frame.bottom(), d.argb(0xFFFFFF, 10));
        }
        for (int gy = 20; gy < ShardLogic.H; gy += 20) {
            d.rect(frame.x(), frame.y() + gy * s, frame.right(), frame.y() + gy * s + 0.3f * s, d.argb(0xFFFFFF, 10));
        }
        d.outline(frame, d.argb(game.hurt() ? 0xFF5C5C : d.accent(), 200));
        Box field = fx.shaken(frame);

        for (Shard shard : game.shards()) shard(d, field, s, shard);
        for (Crystal c : game.crystals()) crystal(d, field, s, c);
        for (Fragment f : fragments) {
            float x = field.x() + f.x * s;
            float y = field.y() + f.y * s;
            float half = f.length * s / 2;
            float cos = (float) Math.cos(f.angle) * half;
            float sin = (float) Math.sin(f.angle) * half;
            d.line(x - cos, y - sin, x + cos, y + sin, 0.8f * s, d.argb(f.color, (int) (255 * f.life / f.maxLife)));
        }
        for (Hunter h : game.hunters()) hunter(d, field, s, h);
        for (Bolt b : game.bolts()) {
            float x = field.x() + b.x * s;
            float y = field.y() + b.y * s;
            d.circle(x, y, 1.8f * s, d.argb(0x9AF0FF, 60));
            d.circle(x, y, 0.9f * s, d.argb(0xFFFFFF, 255));
        }
        fx.render(d, field, s);
        if (!game.over()) ship(d, field, s);

        // Shield bar along the bottom edge, with the dash charge beside it.
        float barW = frame.w() * 0.3f;
        float bx = frame.x() + 4 * s;
        float by = frame.bottom() - 4 * s;
        d.rect(bx, by - 1.5f * s, bx + barW, by, d.argb(0x202634, 220));
        int shieldColor = game.shield() > 35 ? 0x66E0FF : 0xFF6B4D;
        d.rect(bx, by - 1.5f * s, bx + barW * Math.max(0, game.shield()) / 100, by, d.argb(shieldColor, 255));
        float dx = bx + barW + 4 * s;
        float dashW = frame.w() * 0.1f;
        boolean ready = game.dashCharge() >= 1;
        d.rect(dx, by - 1.5f * s, dx + dashW, by, d.argb(0x202634, 220));
        d.rect(dx, by - 1.5f * s, dx + dashW * game.dashCharge(), by,
                d.argb(ready ? 0xFFFFFF : 0x9AF0FF, ready ? (int) (200 + 55 * Math.sin(clock * 6)) : 160));

        if (game.over()) {
            d.banner(frame, newBest ? "New best: " + game.score() : "Score " + game.score(), "Click or Space");
        }
    }

    private void shard(GameDraw d, Box field, float s, Shard shard) {
        // Fades out in its last two seconds, and bobs and glints while it lasts.
        int alpha = (int) (255 * Math.min(1, shard.life / 2));
        float x = field.x() + shard.x * s;
        float y = field.y() + (shard.y + (float) Math.sin(clock * 4 + shard.x) * 0.8f) * s;
        float r = 2.2f * s;
        d.circle(x, y, r * 1.6f, d.argb(0xFFE066, alpha / 6));
        int c = d.argb(0xFFE066, alpha);
        d.line(x, y - r, x + r * 0.7f, y, 0.9f * s, c);
        d.line(x + r * 0.7f, y, x, y + r, 0.9f * s, c);
        d.line(x, y + r, x - r * 0.7f, y, 0.9f * s, c);
        d.line(x - r * 0.7f, y, x, y - r, 0.9f * s, c);
        if ((int) (clock * 3 + shard.x) % 4 == 0) d.circle(x, y, 0.6f * s, d.argb(0xFFFFFF, alpha));
    }

    private void ship(GameDraw d, Box field, float s) {
        float x = field.x() + game.x() * s;
        float y = field.y() + game.y() * s;
        float r = ShardLogic.SHIP_R * s;
        float a = game.angle();
        if (game.dashing()) {
            // Afterimages trailing behind.
            for (int i = 1; i <= 3; i++) {
                float tx = x - (float) Math.cos(a) * r * i * 1.3f;
                float ty = y - (float) Math.sin(a) * r * i * 1.3f;
                hull(d, tx, ty, r, a, s, d.argb(0x9AF0FF, 120 - i * 30));
            }
        }
        boolean blink = game.hurt() && (int) (clock * 12) % 2 == 0;
        hull(d, x, y, r, a, s, d.argb(blink ? 0xFF5C5C : d.accent(), 255));
        if (held(InputConstants.KEY_UP) || held(InputConstants.KEY_W) || game.dashing()) {
            float flame = r * (game.dashing() ? 2.2f : 1.2f) * (0.8f + random.nextFloat() * 0.4f);
            float tx = x - (float) Math.cos(a) * r;
            float ty = y - (float) Math.sin(a) * r;
            float ex = tx - (float) Math.cos(a) * flame;
            float ey = ty - (float) Math.sin(a) * flame;
            d.line(tx, ty, ex, ey, r * 0.6f, d.argb(game.dashing() ? 0x9AF0FF : 0xFF8A3D, 200));
            d.line(tx, ty, tx + (ex - tx) * 0.5f, ty + (ey - ty) * 0.5f, r * 0.3f, d.argb(0xFFF0C0, 255));
        }
        // The shield, a bubble as strong as what is left of it, flaring when hit.
        float strength = Math.max(0, game.shield()) / 100;
        float glow = shieldGlow / SHIELD_GLOW;
        int color = game.shield() > 35 ? 0x66E0FF : 0xFF6B4D;
        float br = r * 2.3f;
        d.circle(x, y, br, d.argb(color, (int) (12 + 25 * strength + 70 * glow)));
        int segments = 18;
        for (int k = 0; k < segments; k++) {
            // Gaps open in the ring as the shield runs down.
            if (k >= Math.ceil(segments * strength)) break;
            double from = k * Math.PI * 2 / segments + clock * 0.8;
            double to = from + Math.PI * 2 / segments * 0.7;
            d.line(x + (float) Math.cos(from) * br, y + (float) Math.sin(from) * br,
                    x + (float) Math.cos(to) * br, y + (float) Math.sin(to) * br, 0.5f * s, d.argb(color, (int) (90 + 150 * glow)));
        }
    }

    private static void hull(GameDraw d, float x, float y, float r, float a, float s, int color) {
        float noseX = x + (float) Math.cos(a) * r * 1.5f;
        float noseY = y + (float) Math.sin(a) * r * 1.5f;
        float lx = x + (float) Math.cos(a + 2.4) * r;
        float ly = y + (float) Math.sin(a + 2.4) * r;
        float rx = x + (float) Math.cos(a - 2.4) * r;
        float ry = y + (float) Math.sin(a - 2.4) * r;
        d.line(noseX, noseY, lx, ly, 1.2f * s, color);
        d.line(noseX, noseY, rx, ry, 1.2f * s, color);
        d.line(lx, ly, rx, ry, 1.2f * s, color);
    }

    private void hunter(GameDraw d, Box field, float s, Hunter h) {
        float x = field.x() + h.x * s;
        float y = field.y() + h.y * s;
        float r = ShardLogic.HUNTER_R * s;
        float a = h.angle();
        int base = h.hitFlash > 0 ? 0xFFFFFF : HUNTER;
        float pulse = 0.5f + 0.5f * (float) Math.sin(clock * 8);
        d.circle(x, y, r * 1.5f, d.argb(base, (int) (25 + 30 * pulse)));
        // An arrowhead pointed where it is going, with a glowing eye.
        float noseX = x + (float) Math.cos(a) * r * 1.3f;
        float noseY = y + (float) Math.sin(a) * r * 1.3f;
        float lx = x + (float) Math.cos(a + 2.5) * r;
        float ly = y + (float) Math.sin(a + 2.5) * r;
        float rx = x + (float) Math.cos(a - 2.5) * r;
        float ry = y + (float) Math.sin(a - 2.5) * r;
        float bx = x - (float) Math.cos(a) * r * 0.3f;
        float by = y - (float) Math.sin(a) * r * 0.3f;
        int c = d.argb(base, 255);
        d.line(noseX, noseY, lx, ly, 1.3f * s, c);
        d.line(noseX, noseY, rx, ry, 1.3f * s, c);
        d.line(lx, ly, bx, by, 1.3f * s, c);
        d.line(rx, ry, bx, by, 1.3f * s, c);
        d.circle(x, y, r * 0.3f, d.argb(0xFFFFFF, (int) (160 + 95 * pulse)));
        // Its health, as dots below it.
        for (int i = 0; i < h.hp(); i++) {
            float px = x - (i - (h.hp() - 1) / 2f) * 2 * s;
            d.circle(px, y + r * 1.7f, 0.5f * s, d.argb(0xFFFFFF, 200));
        }
    }

    private static void crystal(GameDraw d, Box field, float s, Crystal c) {
        float x = field.x() + c.x * s;
        float y = field.y() + c.y * s;
        float r = c.r() * s;
        int tint = TINTS[c.size];
        int color = d.argb(tint, 255);
        d.circle(x, y, r * 1.15f, d.argb(tint, 22));
        // A hexagon that turns slowly, with facet lines through it.
        float px = 0;
        float py = 0;
        for (int i = 0; i <= 6; i++) {
            double a = c.spin + i * Math.PI / 3;
            float vx = x + (float) Math.cos(a) * r;
            float vy = y + (float) Math.sin(a) * r;
            if (i > 0) d.line(px, py, vx, vy, 1.1f * s, color);
            px = vx;
            py = vy;
        }
        for (int i = 0; i < 3; i++) {
            double a = c.spin + i * Math.PI / 3;
            d.line(x + (float) Math.cos(a) * r, y + (float) Math.sin(a) * r,
                    x + (float) Math.cos(a + Math.PI) * r, y + (float) Math.sin(a + Math.PI) * r,
                    0.5f * s, d.argb(tint, i == 0 ? 120 : 50));
        }
        // A glint on the upper facet.
        double g = c.spin + Math.PI * 4 / 3;
        d.circle(x + (float) Math.cos(g) * r * 0.55f, y + (float) Math.sin(g) * r * 0.55f, 0.6f * s, d.argb(0xFFFFFF, 180));
    }
}
