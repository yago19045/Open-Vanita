package vanita.client.impl.gui.games;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Shard Field: a ship in a walled {@value #W}×{@value #H} arena, where everything bounces off the walls. Shooting
 * a crystal splits it in two smaller ones; the smallest shatter and leave a shard to collect, which raises the
 * score multiplier and tops the shield up. Crystals hitting the ship drain its shield; at zero it is over. Clear
 * the arena for the next, bigger wave. A dash throws the ship forward, unhurt, smashing what it rams; from wave
 * {@value #HUNTER_WAVE} hunters come after the ship and take a few bolts to bring down.
 */
public final class ShardLogic {

    public static final float W = 220;
    public static final float H = 150;
    public static final float SHIP_R = 4;
    public static final float[] SIZES = {3.5f, 6.5f, 11};
    static final float TURN = 4.2f;
    static final float THRUST = 120;
    static final float DRAG = 0.6f;
    static final float MAX_SPEED = 120;
    static final float SHOT_SPEED = 200;
    static final float SHOT_LIFE = 0.9f;
    static final float FIRE_EVERY = 0.2f;
    static final float SHIELD_REGEN = 3;
    static final float HIT_COOLDOWN = 0.6f;
    static final float SHARD_LIFE = 6;
    static final float WALL_BOUNCE = 0.7f;
    static final float DASH_SPEED = 260;
    static final float DASH_TIME = 0.25f;
    static final float DASH_COOLDOWN = 2.5f;
    static final int HUNTER_WAVE = 4;
    static final int HUNTER_HP = 3;
    static final float HUNTER_R = 4.5f;
    static final float HUNTER_STEER = 1.6f;
    static final int HUNTER_DAMAGE = 20;
    static final int HUNTER_POINTS = 150;

    /** What happened during the last {@link #update}, for the screen's sounds and effects. */
    public static final int SPLIT = 1;
    public static final int SHATTER = 1 << 1;
    public static final int SHARD = 1 << 2;
    public static final int HURT = 1 << 3;
    public static final int HUNTER_HIT = 1 << 4;
    public static final int HUNTER_DOWN = 1 << 5;
    public static final int WAVE = 1 << 6;
    public static final int WALL = 1 << 7;

    public static final class Crystal {
        public float x;
        public float y;
        float vx;
        float vy;
        public final int size;
        public float spin;

        Crystal(float x, float y, float vx, float vy, int size) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.size = size;
        }

        public float r() {
            return SIZES[size];
        }
    }

    public static final class Bolt {
        public float x;
        public float y;
        final float vx;
        final float vy;
        float life = SHOT_LIFE;

        Bolt(float x, float y, float vx, float vy) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
        }
    }

    /** A seeker that steers after the ship and takes {@value #HUNTER_HP} bolts. */
    public static final class Hunter {
        public float x;
        public float y;
        float vx;
        float vy;
        int hp = HUNTER_HP;
        public float hitFlash;

        Hunter(float x, float y) {
            this.x = x;
            this.y = y;
        }

        public float angle() {
            return (float) Math.atan2(vy, vx);
        }

        public int hp() {
            return hp;
        }
    }

    public static final class Shard {
        public final float x;
        public final float y;
        public float life = SHARD_LIFE;

        Shard(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    private final Random random;
    private final List<Crystal> crystals = new ArrayList<>();
    private final List<Bolt> bolts = new ArrayList<>();
    private final List<Shard> shards = new ArrayList<>();
    private final List<Hunter> hunters = new ArrayList<>();
    /** Crystals and hunters destroyed during the last update, for the screen's fragments. */
    private final List<Crystal> broken = new ArrayList<>();
    private final List<Hunter> downed = new ArrayList<>();
    private float x;
    private float y;
    private float vx;
    private float vy;
    private float angle;
    private float shield;
    private float hitCooldown;
    private float fireCooldown;
    private int wave;
    private int score;
    private int multiplier;
    private float dashing;
    private float dashCooldown;
    private int events;

    public ShardLogic(Random random) {
        this.random = random;
        reset();
    }

    public void reset() {
        crystals.clear();
        bolts.clear();
        shards.clear();
        hunters.clear();
        broken.clear();
        downed.clear();
        dashing = 0;
        dashCooldown = 0;
        x = W / 2;
        y = H / 2;
        vx = 0;
        vy = 0;
        angle = (float) -Math.PI / 2;
        shield = 100;
        wave = 0;
        score = 0;
        multiplier = 1;
        nextWave();
    }

    private void nextWave() {
        wave++;
        for (int i = 0; i < 2 + wave; i++) {
            // Big crystals start along the edges, away from the ship.
            float cx;
            float cy;
            do {
                cx = SIZES[2] + random.nextFloat() * (W - 2 * SIZES[2]);
                cy = SIZES[2] + random.nextFloat() * (H - 2 * SIZES[2]);
            } while (Math.hypot(cx - x, cy - y) < 50);
            float dir = random.nextFloat() * (float) Math.PI * 2;
            float speed = 18 + random.nextFloat() * 12 + wave * 2;
            crystals.add(new Crystal(cx, cy, (float) Math.cos(dir) * speed, (float) Math.sin(dir) * speed, 2));
        }
        int count = wave < HUNTER_WAVE ? 0 : 1 + (wave - HUNTER_WAVE) / 3;
        for (int i = 0; i < count; i++) {
            // From the corners farthest from the ship.
            float hx = x < W / 2 ? W - 10 : 10;
            float hy = (y < H / 2) == (i % 2 == 0) ? H - 10 : 10;
            hunters.add(new Hunter(hx, hy));
        }
    }

    /** Throws the ship forward for a moment, unhurt and smashing whatever it rams. False while it recharges. */
    public boolean dash() {
        if (over() || dashCooldown > 0) return false;
        dashing = DASH_TIME;
        dashCooldown = DASH_COOLDOWN;
        vx = (float) Math.cos(angle) * DASH_SPEED;
        vy = (float) Math.sin(angle) * DASH_SPEED;
        return true;
    }

    /** {@code turn}: -1 left, 1 right. */
    public void update(float dt, int turn, boolean thrust, boolean fire) {
        events = 0;
        broken.clear();
        downed.clear();
        if (over()) return;
        dashing = Math.max(0, dashing - dt);
        dashCooldown = Math.max(0, dashCooldown - dt);
        angle += turn * TURN * dt;
        if (thrust) {
            vx += (float) Math.cos(angle) * THRUST * dt;
            vy += (float) Math.sin(angle) * THRUST * dt;
        }
        float drag = (float) Math.pow(DRAG, dt);
        vx *= drag;
        vy *= drag;
        float speed = (float) Math.hypot(vx, vy);
        float cap = dashing > 0 ? DASH_SPEED : MAX_SPEED;
        if (speed > cap) {
            vx *= cap / speed;
            vy *= cap / speed;
        }
        x += vx * dt;
        y += vy * dt;
        float beforeVx = vx;
        float beforeVy = vy;
        float[] ship = bounce(x, y, vx, vy, SHIP_R, WALL_BOUNCE);
        x = ship[0];
        y = ship[1];
        vx = ship[2];
        vy = ship[3];
        if ((beforeVx != vx || beforeVy != vy) && Math.hypot(beforeVx, beforeVy) > 40) events |= WALL;
        shield = Math.min(100, shield + SHIELD_REGEN * dt);
        hitCooldown = Math.max(0, hitCooldown - dt);

        fireCooldown -= dt;
        if (fire && fireCooldown <= 0) {
            fireCooldown = FIRE_EVERY;
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);
            bolts.add(new Bolt(x + cos * SHIP_R, y + sin * SHIP_R, cos * SHOT_SPEED + vx, sin * SHOT_SPEED + vy));
        }

        for (Crystal c : crystals) {
            c.x += c.vx * dt;
            c.y += c.vy * dt;
            c.spin += dt * (3 - c.size);
            // Crystals keep their speed off the walls; only the ship loses some.
            float[] b = bounce(c.x, c.y, c.vx, c.vy, c.r(), 1);
            c.x = b[0];
            c.y = b[1];
            c.vx = b[2];
            c.vy = b[3];
        }

        for (Hunter h : hunters) {
            h.hitFlash = Math.max(0, h.hitFlash - dt);
            // Steers toward the ship, a little quicker each wave.
            float dx = x - h.x;
            float dy = y - h.y;
            float dist = Math.max(1, (float) Math.hypot(dx, dy));
            float want = 32 + wave * 2;
            float steer = Math.min(1, HUNTER_STEER * dt);
            h.vx += (dx / dist * want - h.vx) * steer;
            h.vy += (dy / dist * want - h.vy) * steer;
            h.x += h.vx * dt;
            h.y += h.vy * dt;
            float[] b = bounce(h.x, h.y, h.vx, h.vy, HUNTER_R, 1);
            h.x = b[0];
            h.y = b[1];
            h.vx = b[2];
            h.vy = b[3];
        }

        for (Iterator<Bolt> it = bolts.iterator(); it.hasNext(); ) {
            Bolt b = it.next();
            b.x += b.vx * dt;
            b.y += b.vy * dt;
            b.life -= dt;
            if (b.life <= 0 || b.x < 0 || b.y < 0 || b.x > W || b.y > H) {
                it.remove();
                continue;
            }
            Crystal hit = null;
            for (Crystal c : crystals) {
                if (Math.hypot(b.x - c.x, b.y - c.y) < c.r()) {
                    hit = c;
                    break;
                }
            }
            if (hit != null) {
                it.remove();
                shatter(hit, b.vx, b.vy);
                continue;
            }
            for (Hunter h : hunters) {
                if (Math.hypot(b.x - h.x, b.y - h.y) >= HUNTER_R + 1) continue;
                it.remove();
                damage(h, 1);
                break;
            }
        }

        for (Crystal c : new ArrayList<>(crystals)) {
            float dx = x - c.x;
            float dy = y - c.y;
            float dist = (float) Math.hypot(dx, dy);
            if (dist >= c.r() + SHIP_R || dist == 0) continue;
            if (dashing > 0) {
                shatter(c, vx, vy);
                continue;
            }
            // Knocked clear, and the shield takes the blow.
            float nx = dx / dist;
            float ny = dy / dist;
            x = c.x + nx * (c.r() + SHIP_R);
            y = c.y + ny * (c.r() + SHIP_R);
            vx = nx * 60;
            vy = ny * 60;
            if (hitCooldown <= 0) hurt(15 + c.size * 10);
        }

        for (Hunter h : new ArrayList<>(hunters)) {
            float dx = x - h.x;
            float dy = y - h.y;
            float dist = (float) Math.hypot(dx, dy);
            if (dist >= HUNTER_R + SHIP_R || dist == 0) continue;
            if (dashing > 0) {
                damage(h, HUNTER_HP);
                continue;
            }
            float nx = dx / dist;
            float ny = dy / dist;
            x = h.x + nx * (HUNTER_R + SHIP_R);
            y = h.y + ny * (HUNTER_R + SHIP_R);
            vx = nx * 60;
            vy = ny * 60;
            h.vx = -nx * 50;
            h.vy = -ny * 50;
            if (hitCooldown <= 0) hurt(HUNTER_DAMAGE);
        }

        for (Iterator<Shard> it = shards.iterator(); it.hasNext(); ) {
            Shard s = it.next();
            s.life -= dt;
            if (s.life <= 0) it.remove();
            else if (Math.hypot(s.x - x, s.y - y) < SHIP_R + 3) {
                it.remove();
                multiplier = Math.min(8, multiplier + 1);
                shield = Math.min(100, shield + 10);
                score += 25 * multiplier;
                events |= SHARD;
            }
        }

        if (crystals.isEmpty() && hunters.isEmpty()) {
            score += wave * 250;
            nextWave();
            events |= WAVE;
        }
    }

    private void hurt(int amount) {
        hitCooldown = HIT_COOLDOWN;
        shield -= amount;
        multiplier = 1;
        events |= HURT;
    }

    private void damage(Hunter h, int amount) {
        h.hp -= amount;
        h.hitFlash = 0.1f;
        if (h.hp > 0) {
            events |= HUNTER_HIT;
            return;
        }
        hunters.remove(h);
        downed.add(h);
        score += HUNTER_POINTS * multiplier;
        events |= HUNTER_DOWN;
    }

    private void shatter(Crystal c, float hitVx, float hitVy) {
        crystals.remove(c);
        broken.add(c);
        score += (3 - c.size) * 20 * multiplier;
        if (c.size == 0) {
            shards.add(new Shard(c.x, c.y));
            events |= SHATTER;
            return;
        }
        events |= SPLIT;
        // Two halves fly apart, across the bolt's path.
        float len = (float) Math.hypot(hitVx, hitVy);
        float px = len == 0 ? 1 : -hitVy / len;
        float py = len == 0 ? 0 : hitVx / len;
        float speed = (float) Math.hypot(c.vx, c.vy) * 1.2f + 10;
        for (int side = -1; side <= 1; side += 2) {
            crystals.add(new Crystal(c.x + px * side * 2, c.y + py * side * 2,
                    c.vx * 0.4f + px * side * speed, c.vy * 0.4f + py * side * speed, c.size - 1));
        }
    }

    /** Keeps a round thing of radius {@code r} inside the arena, bouncing it off the walls. */
    private static float[] bounce(float x, float y, float vx, float vy, float r, float keep) {
        if (x < r) {
            x = r;
            vx = Math.abs(vx) * keep;
        } else if (x > W - r) {
            x = W - r;
            vx = -Math.abs(vx) * keep;
        }
        if (y < r) {
            y = r;
            vy = Math.abs(vy) * keep;
        } else if (y > H - r) {
            y = H - r;
            vy = -Math.abs(vy) * keep;
        }
        return new float[]{x, y, vx, vy};
    }

    /** For tests: one crystal of {@code size}, still, at a known place. */
    Crystal only(int size, float cx, float cy) {
        crystals.clear();
        Crystal c = new Crystal(cx, cy, 0, 0, size);
        crystals.add(c);
        return c;
    }

    /** For tests. */
    void place(float px, float py, float facing) {
        x = px;
        y = py;
        vx = 0;
        vy = 0;
        angle = facing;
    }

    /** For tests: a hunter at a known place, sitting still. */
    Hunter hunt(float hx, float hy) {
        Hunter h = new Hunter(hx, hy);
        hunters.add(h);
        return h;
    }

    /** For tests: straight to wave {@code next}, with its crystals and hunters. */
    void skipTo(int next) {
        crystals.clear();
        hunters.clear();
        wave = next - 1;
        nextWave();
    }

    /** Whether any of the event flags, such as {@link #SPLIT}, came up during the last update. */
    public boolean happened(int event) {
        return (events & event) != 0;
    }

    public boolean dashing() {
        return dashing > 0;
    }

    /** How charged the dash is, 0 just used to 1 ready. */
    public float dashCharge() {
        return 1 - dashCooldown / DASH_COOLDOWN;
    }

    public List<Hunter> hunters() {
        return hunters;
    }

    public List<Crystal> broken() {
        return broken;
    }

    public List<Hunter> downed() {
        return downed;
    }

    public float vy() {
        return vy;
    }

    public float x() {
        return x;
    }

    public float y() {
        return y;
    }

    public float vx() {
        return vx;
    }

    public float angle() {
        return angle;
    }

    public float shield() {
        return shield;
    }

    public boolean hurt() {
        return hitCooldown > 0;
    }

    public List<Crystal> crystals() {
        return crystals;
    }

    public List<Bolt> bolts() {
        return bolts;
    }

    public List<Shard> shards() {
        return shards;
    }

    public int wave() {
        return wave;
    }

    public int score() {
        return score;
    }

    public int multiplier() {
        return multiplier;
    }

    public boolean over() {
        return shield <= 0;
    }
}
