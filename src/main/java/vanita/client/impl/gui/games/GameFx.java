package vanita.client.impl.gui.games;

import vanita.client.impl.gui.games.GameDraw.Box;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * The little extras a game draws over itself: particles, rising score text, a shake and a flash. Positions are in
 * the game's own units; {@link #render} maps them onto the field with its scale.
 */
final class GameFx {

    private static final class Particle {
        float x;
        float y;
        float vx;
        float vy;
        float life;
        float max;
        float size;
        float gravity;
        int color;
    }

    private static final class Floater {
        String text;
        float x;
        float y;
        float life;
        int color;
    }

    private static final float FLOAT_LIFE = 0.9f;

    private final List<Particle> particles = new ArrayList<>();
    private final List<Floater> floaters = new ArrayList<>();
    private final Random random = new Random();
    private float shake;
    private float flash;
    private int flashColor;

    void update(float dt) {
        for (Iterator<Particle> it = particles.iterator(); it.hasNext(); ) {
            Particle p = it.next();
            p.life -= dt;
            if (p.life <= 0) {
                it.remove();
                continue;
            }
            p.vy += p.gravity * dt;
            float drag = (float) Math.pow(0.15, dt);
            p.vx *= drag;
            p.vy *= drag;
            p.x += p.vx * dt;
            p.y += p.vy * dt;
        }
        for (Iterator<Floater> it = floaters.iterator(); it.hasNext(); ) {
            Floater f = it.next();
            f.life -= dt;
            f.y -= dt * 1.2f;
            if (f.life <= 0) it.remove();
        }
        shake = Math.max(0, shake - dt * (shake * 6 + 2));
        flash = Math.max(0, flash - dt * 2.5f);
    }

    /** {@code count} particles flying out from a point, {@code speed} in units per second. */
    void burst(float x, float y, int count, float speed, int color, float size, float life) {
        burst(x, y, count, speed, color, size, life, 0);
    }

    void burst(float x, float y, int count, float speed, int color, float size, float life, float gravity) {
        for (int i = 0; i < count && particles.size() < 600; i++) {
            Particle p = new Particle();
            double angle = random.nextDouble() * Math.PI * 2;
            float v = speed * (0.35f + random.nextFloat() * 0.65f);
            p.x = x;
            p.y = y;
            p.vx = (float) Math.cos(angle) * v;
            p.vy = (float) Math.sin(angle) * v;
            p.max = life * (0.6f + random.nextFloat() * 0.4f);
            p.life = p.max;
            p.size = size * (0.6f + random.nextFloat() * 0.6f);
            p.gravity = gravity;
            p.color = color;
            particles.add(p);
        }
    }

    /** One particle with a given heading, for trails and exhaust. */
    void puff(float x, float y, float vx, float vy, int color, float size, float life) {
        if (particles.size() >= 600) return;
        Particle p = new Particle();
        p.x = x;
        p.y = y;
        p.vx = vx;
        p.vy = vy;
        p.max = life;
        p.life = life;
        p.size = size;
        p.color = color;
        particles.add(p);
    }

    /** Text that rises and fades, in units of the game; it rises about one unit a second. */
    void text(String text, float x, float y, int color) {
        Floater f = new Floater();
        f.text = text;
        f.x = x;
        f.y = y;
        f.life = FLOAT_LIFE;
        f.color = color;
        floaters.add(f);
    }

    /** {@code amount} in screen pixels; a bigger shake replaces a smaller one. */
    void shake(float amount) {
        shake = Math.max(shake, amount);
    }

    void flash(int rgb, float strength) {
        flashColor = rgb;
        flash = Math.max(flash, strength);
    }

    void clear() {
        particles.clear();
        floaters.clear();
        shake = 0;
        flash = 0;
    }

    /** {@code field} moved by the shake, for this frame. */
    Box shaken(Box field) {
        if (shake <= 0.05f) return field;
        float dx = (random.nextFloat() * 2 - 1) * shake;
        float dy = (random.nextFloat() * 2 - 1) * shake;
        return new Box(field.x() + dx, field.y() + dy, field.w(), field.h());
    }

    /** Particles, text and flash over {@code field}, where one game unit is {@code scale} pixels. */
    void render(GameDraw d, Box field, float scale) {
        for (Particle p : particles) {
            float t = p.life / p.max;
            float r = Math.max(0.3f, p.size * scale * (0.4f + 0.6f * t));
            float x = field.x() + p.x * scale;
            float y = field.y() + p.y * scale;
            d.rect(x - r / 2, y - r / 2, x + r / 2, y + r / 2, d.argb(p.color, (int) (255 * Math.min(1, t * 1.5f))));
        }
        for (Floater f : floaters) {
            int alpha = (int) (255 * Math.min(1, f.life / FLOAT_LIFE * 2));
            // The font draws nearly clear text as solid, so the last frames are skipped.
            if (alpha < 12) continue;
            d.centered(f.text, field.x() + f.x * scale, field.y() + f.y * scale - d.fontH() / 2f, d.argb(f.color, alpha));
        }
        if (flash > 0) {
            d.rect(field.x(), field.y(), field.right(), field.bottom(), d.argb(flashColor, (int) (110 * Math.min(1, flash))));
        }
    }
}
