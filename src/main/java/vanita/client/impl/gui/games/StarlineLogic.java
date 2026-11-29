package vanita.client.impl.gui.games;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Starline: a ship at the bottom of a {@value #W}×{@value #H} field against waves that sweep down from the top.
 * Drifters fall straight, weavers swing side to side, tanks take three hits and fire more, and every
 * {@value #BOSS_EVERY}th wave a boss holds the top of the screen and sprays fire. Some kills drop a twin-shot
 * power-up or a shield that soaks up one hit. Two bombs a life clear the screen. Three lives, with a moment of
 * safety after each hit.
 */
public final class StarlineLogic {

    public static final float W = 160;
    public static final float H = 200;
    public static final int LIVES = 3;
    public static final float SHIP_R = 4;
    public static final int BOMBS = 2;
    static final float SHIP_SPEED = 110;
    static final float SHOT_SPEED = 230;
    static final float FIRE_EVERY = 0.18f;
    static final float SAFE_TIME = 2;
    static final float TWIN_TIME = 10;
    static final float SHIP_TOP = H * 0.6f;
    static final int BOSS_EVERY = 5;
    /** Where the boss stops coming down. */
    static final float BOSS_Y = 32;
    static final int BOMB_DAMAGE = 10;

    /** What happened during the last {@link #update} or {@link #bomb}, for the screen's sounds and effects. */
    public static final int HIT = 1;
    public static final int KILL = 1 << 1;
    public static final int HURT = 1 << 2;
    public static final int TWIN = 1 << 3;
    public static final int SHIELD = 1 << 4;
    public static final int SHIELD_BREAK = 1 << 5;
    public static final int BOMB = 1 << 6;
    public static final int WAVE = 1 << 7;
    public static final int BOSS = 1 << 8;
    public static final int BOSS_DOWN = 1 << 9;

    public enum Kind {
        DRIFTER(1, 5, 100), WEAVER(1, 5, 150), TANK(3, 7, 300), BOSS(30, 14, 3000);

        public final int hp;
        public final float r;
        public final int points;

        Kind(int hp, float r, int points) {
            this.hp = hp;
            this.r = r;
            this.points = points;
        }
    }

    public static final class Enemy {
        public final Kind kind;
        public float x;
        public float y;
        final float baseX;
        float age;
        float fireIn;
        int hp;
        int maxHp;
        public float hitFlash;

        Enemy(Kind kind, float x, float y, float fireIn) {
            this.kind = kind;
            this.x = x;
            this.baseX = x;
            this.y = y;
            this.hp = kind.hp;
            this.maxHp = kind.hp;
            this.fireIn = fireIn;
        }

        public int hp() {
            return hp;
        }

        public int maxHp() {
            return maxHp;
        }
    }

    public static final class Shot {
        public float x;
        public float y;
        final float vx;
        final float vy;
        public final boolean hostile;

        Shot(float x, float y, float vx, float vy, boolean hostile) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.hostile = hostile;
        }
    }

    public enum Perk {
        TWIN, SHIELD
    }

    public static final class Pickup {
        public final Perk perk;
        public float x;
        public float y;

        Pickup(Perk perk, float x, float y) {
            this.perk = perk;
            this.x = x;
            this.y = y;
        }
    }

    private record Spawn(float at, Kind kind, float x) {
    }

    private final Random random;
    private final List<Enemy> enemies = new ArrayList<>();
    private final List<Shot> shots = new ArrayList<>();
    private final List<Pickup> pickups = new ArrayList<>();
    private final List<Spawn> queue = new ArrayList<>();
    /** Enemies destroyed during the last update or bomb, for the explosions. */
    private final List<Enemy> killed = new ArrayList<>();
    private float shipX;
    private float shipY;
    private float waveTime;
    private float fireCooldown;
    private float safe;
    private float twin;
    private boolean shield;
    private int bombs;
    private int wave;
    private int score;
    private int lives;
    private int events;

    public StarlineLogic(Random random) {
        this.random = random;
        reset();
    }

    public void reset() {
        enemies.clear();
        shots.clear();
        pickups.clear();
        queue.clear();
        killed.clear();
        shipX = W / 2;
        shipY = H - 20;
        wave = 0;
        score = 0;
        lives = LIVES;
        safe = 0;
        twin = 0;
        shield = false;
        bombs = BOMBS;
        fireCooldown = 0;
        events = 0;
        nextWave();
    }

    private void nextWave() {
        wave++;
        waveTime = 0;
        if (wave % BOSS_EVERY == 0) {
            queue.add(new Spawn(1, Kind.BOSS, W / 2));
            int escorts = wave / BOSS_EVERY * 2;
            for (int i = 0; i < escorts; i++) queue.add(new Spawn(4 + i * 1.5f, Kind.DRIFTER, 15 + random.nextFloat() * (W - 30)));
            events |= BOSS;
            return;
        }
        int count = 5 + wave * 2;
        for (int i = 0; i < count; i++) {
            Kind kind = wave >= 3 && i % 5 == 4 ? Kind.TANK : wave >= 2 && i % 3 == 1 ? Kind.WEAVER : Kind.DRIFTER;
            float x = 15 + random.nextFloat() * (W - 30);
            queue.add(new Spawn(0.6f + i * Math.max(0.35f, 0.9f - wave * 0.06f), kind, x));
        }
    }

    /** {@code dx}/{@code dy}: -1, 0 or 1 from the keys held. */
    public void update(float dt, int dx, int dy, boolean firing) {
        events = 0;
        killed.clear();
        if (over()) return;
        waveTime += dt;
        safe = Math.max(0, safe - dt);
        twin = Math.max(0, twin - dt);
        shipX = clamp(shipX + dx * SHIP_SPEED * dt, SHIP_R, W - SHIP_R);
        shipY = clamp(shipY + dy * SHIP_SPEED * dt, SHIP_TOP, H - SHIP_R - 2);

        fireCooldown -= dt;
        if (firing && fireCooldown <= 0) {
            fireCooldown = FIRE_EVERY;
            if (twin > 0) {
                shots.add(new Shot(shipX - 3, shipY - SHIP_R, 0, -SHOT_SPEED, false));
                shots.add(new Shot(shipX + 3, shipY - SHIP_R, 0, -SHOT_SPEED, false));
            } else {
                shots.add(new Shot(shipX, shipY - SHIP_R, 0, -SHOT_SPEED, false));
            }
        }

        for (Iterator<Spawn> it = queue.iterator(); it.hasNext(); ) {
            Spawn s = it.next();
            if (s.at() > waveTime) continue;
            Enemy e = new Enemy(s.kind(), s.x(), s.kind() == Kind.BOSS ? -20 : -8, 1 + random.nextFloat() * 2);
            if (e.kind == Kind.BOSS) e.hp = e.maxHp = Kind.BOSS.hp + wave * 2;
            enemies.add(e);
            it.remove();
        }

        float fall = 22 + wave * 2.5f;
        boolean rammed = false;
        for (Iterator<Enemy> it = enemies.iterator(); it.hasNext(); ) {
            Enemy e = it.next();
            e.age += dt;
            e.hitFlash = Math.max(0, e.hitFlash - dt);
            if (e.kind == Kind.BOSS) {
                boss(e, dt);
                continue;
            }
            e.y += fall * (e.kind == Kind.TANK ? 0.7f : 1) * dt;
            if (e.kind == Kind.WEAVER) e.x = clamp(e.baseX + (float) Math.sin(e.age * 2.2) * 28, 6, W - 6);
            e.fireIn -= dt;
            if (e.fireIn <= 0 && e.y > 0 && e.y < SHIP_TOP) {
                e.fireIn = (e.kind == Kind.TANK ? 1.1f : 2.2f) + random.nextFloat() * 1.5f;
                aim(e.x, e.y, 0, 75 + wave * 4);
            }
            if (e.y > H + 10) it.remove();
            else if (Math.hypot(e.x - shipX, e.y - shipY) < e.kind.r + SHIP_R) {
                it.remove();
                killed.add(e);
                rammed = true;
            }
        }
        if (rammed) hurt();

        boolean struck = false;
        for (Iterator<Shot> it = shots.iterator(); it.hasNext(); ) {
            Shot s = it.next();
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            if (s.y < -5 || s.y > H + 5 || s.x < -5 || s.x > W + 5) {
                it.remove();
                continue;
            }
            if (s.hostile) {
                if (Math.hypot(s.x - shipX, s.y - shipY) < SHIP_R) {
                    it.remove();
                    struck = true;
                }
                continue;
            }
            Enemy hit = null;
            for (Enemy e : enemies) {
                if (Math.hypot(s.x - e.x, s.y - e.y) < e.kind.r) {
                    hit = e;
                    break;
                }
            }
            if (hit == null) continue;
            it.remove();
            damage(hit, 1);
        }
        // Only after the loop: a hit clears the hostile shots, which cannot happen while walking the list.
        if (struck) hurt();

        for (Iterator<Pickup> it = pickups.iterator(); it.hasNext(); ) {
            Pickup p = it.next();
            p.y += 40 * dt;
            if (p.y > H + 5) it.remove();
            else if (Math.hypot(p.x - shipX, p.y - shipY) < SHIP_R + 4) {
                it.remove();
                score += 50;
                if (p.perk == Perk.TWIN) {
                    twin = TWIN_TIME;
                    events |= TWIN;
                } else {
                    shield = true;
                    events |= SHIELD;
                }
            }
        }

        if (enemies.isEmpty() && queue.isEmpty()) {
            score += wave * 200;
            events |= WAVE;
            nextWave();
        }
    }

    /** The boss comes down to the top of the field, sways across it and sprays a fan of shots. */
    private void boss(Enemy e, float dt) {
        e.y = Math.min(BOSS_Y, e.y + 20 * dt);
        e.x = W / 2 + (float) Math.sin(e.age * 0.8) * 45;
        e.fireIn -= dt;
        if (e.fireIn > 0 || e.y < BOSS_Y) return;
        e.fireIn = Math.max(0.8f, 1.6f - wave * 0.03f);
        float speed = 70 + wave * 3;
        // A fan straight down, with one aimed shot in every other volley.
        for (int k = -2; k <= 2; k++) {
            double a = Math.PI / 2 + k * 0.28 + (e.age % 2 < 1 ? 0.14 : 0);
            shots.add(new Shot(e.x, e.y + e.kind.r, (float) Math.cos(a) * speed, (float) Math.sin(a) * speed, true));
        }
        if (e.age % 2 < 1) aim(e.x, e.y, e.kind.r, speed * 1.2f);
    }

    /** A hostile shot from a point straight at the ship. */
    private void aim(float x, float y, float below, float speed) {
        float ax = shipX - x;
        float ay = shipY - (y + below);
        float len = (float) Math.hypot(ax, ay);
        if (len < 0.01f) return;
        shots.add(new Shot(x, y + below, ax / len * speed, ay / len * speed, true));
    }

    private void damage(Enemy e, int amount) {
        e.hp -= amount;
        e.hitFlash = 0.08f;
        events |= HIT;
        if (e.hp > 0) return;
        enemies.remove(e);
        killed.add(e);
        score += e.kind.points;
        events |= e.kind == Kind.BOSS ? BOSS_DOWN : KILL;
        float roll = random.nextFloat();
        if (e.kind == Kind.BOSS || roll < 0.08f) pickups.add(new Pickup(Perk.TWIN, e.x, e.y));
        else if (roll < 0.13f) pickups.add(new Pickup(Perk.SHIELD, e.x, e.y));
    }

    /** Destroys everything but a boss on the field, which takes a heavy hit instead, and all hostile fire. */
    public boolean bomb() {
        if (over() || bombs <= 0) return false;
        bombs--;
        events = BOMB;
        killed.clear();
        shots.removeIf(s -> s.hostile);
        for (Enemy e : new ArrayList<>(enemies)) {
            if (e.y < -5) continue;
            damage(e, e.kind == Kind.BOSS ? BOMB_DAMAGE : e.hp);
        }
        return true;
    }

    private void hurt() {
        if (safe > 0) return;
        // Hostile fire is cleared so a hit is not followed straight by another.
        shots.removeIf(s -> s.hostile);
        if (shield) {
            shield = false;
            safe = SAFE_TIME / 2;
            events |= SHIELD_BREAK;
            return;
        }
        lives--;
        safe = SAFE_TIME;
        twin = 0;
        bombs = BOMBS;
        events |= HURT;
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    /** For tests: a lone enemy with nothing else to come. */
    Enemy only(Kind kind, float x, float y) {
        queue.clear();
        enemies.clear();
        Enemy e = new Enemy(kind, x, y, 99);
        enemies.add(e);
        return e;
    }

    /** For tests: straight on to the start of {@code next}. */
    void skipTo(int next) {
        queue.clear();
        enemies.clear();
        wave = next - 1;
        nextWave();
    }

    /** For tests: a power-up right where the ship is. */
    void drop(Perk perk) {
        pickups.add(new Pickup(perk, shipX, shipY));
    }

    /** For tests. */
    void shoot(float x, float y, float vx, float vy, boolean hostile) {
        shots.add(new Shot(x, y, vx, vy, hostile));
    }

    public float shipX() {
        return shipX;
    }

    public float shipY() {
        return shipY;
    }

    public List<Enemy> enemies() {
        return enemies;
    }

    public List<Shot> shots() {
        return shots;
    }

    public List<Pickup> pickups() {
        return pickups;
    }

    public List<Enemy> killed() {
        return killed;
    }

    public boolean safe() {
        return safe > 0;
    }

    public boolean twin() {
        return twin > 0;
    }

    public boolean shield() {
        return shield;
    }

    public int bombs() {
        return bombs;
    }

    /** The boss on the field, or null. */
    public Enemy boss() {
        for (Enemy e : enemies) if (e.kind == Kind.BOSS) return e;
        return null;
    }

    public int wave() {
        return wave;
    }

    public int score() {
        return score;
    }

    public int lives() {
        return lives;
    }

    /** Whether any of the event flags, such as {@link #KILL}, came up during the last update or bomb. */
    public boolean happened(int event) {
        return (events & event) != 0;
    }

    public boolean over() {
        return lives <= 0;
    }
}
