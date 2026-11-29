package vanita.client.impl.gui.games;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Orb Run: a fresh maze every level, an orb on every open tile, drones on patrol. A drone that sees you down a
 * straight corridor comes for you; touching one costs a life. Power cells freeze every drone for a while, and a
 * frozen drone is harmless to walk through. Halfway through a level a bonus fruit shows up for a few seconds.
 * Collect every orb to go down a level, where the drones are quicker. Getting caught and finishing a level both
 * hold the game still for a moment, for the screen to show it.
 */
public final class OrbLogic {

    public static final int W = 21;
    public static final int H = 15;
    public static final int LIVES = 3;
    static final int DRONES = 3;
    static final int CELLS = 4;
    static final int SIGHT = 8;
    static final float FREEZE = 5;
    static final float PLAYER_STEP = 0.14f;
    static final float DRONE_STEP = 0.24f;
    static final float FRUIT_TIME = 9;
    static final int FRUIT_POINTS = 200;
    static final float DEATH_TIME = 1.2f;
    static final float LEVEL_PAUSE = 1.6f;

    /** What happened during the last {@link #update}, for the screen's sounds and effects. */
    public static final int ORB = 1;
    public static final int CELL = 1 << 1;
    public static final int FRUIT_SHOWS = 1 << 2;
    public static final int FRUIT = 1 << 3;
    public static final int FRUIT_GONE = 1 << 4;
    public static final int CAUGHT = 1 << 5;
    public static final int LEVEL = 1 << 6;

    public enum Dir {
        UP(0, -1), DOWN(0, 1), LEFT(-1, 0), RIGHT(1, 0);

        public final int dx;
        public final int dy;

        Dir(int dx, int dy) {
            this.dx = dx;
            this.dy = dy;
        }

        Dir back() {
            return switch (this) {
                case UP -> DOWN;
                case DOWN -> UP;
                case LEFT -> RIGHT;
                case RIGHT -> LEFT;
            };
        }
    }

    public static final class Mover {
        public int x;
        public int y;
        /** Where it was before its last step, for drawing it sliding across. */
        public int fromX;
        public int fromY;
        Dir dir;
        float timer;
        final int homeX;
        final int homeY;

        Mover(int x, int y) {
            this.x = this.fromX = this.homeX = x;
            this.y = this.fromY = this.homeY = y;
        }

        void home() {
            x = fromX = homeX;
            y = fromY = homeY;
            dir = null;
            timer = 0;
        }

        void moveTo(int nx, int ny) {
            fromX = x;
            fromY = y;
            x = nx;
            y = ny;
        }
    }

    private final Random random;
    private boolean[][] wall;
    private boolean[][] orb;
    private boolean[][] cell;
    private Mover player;
    private final List<Mover> drones = new ArrayList<>();
    private Dir wanted;
    private int orbsLeft;
    private int score;
    private int lives;
    private int level;
    private float frozen;
    private boolean over;
    /** Orbs the level started with, for when the fruit comes. */
    private int total;
    private int fruitX;
    private int fruitY;
    private float fruitLeft;
    private boolean fruitShown;
    /** Seconds left of the caught pause, and of the pause before the next maze. */
    private float dying;
    private float transition;
    private int events;

    public OrbLogic(Random random) {
        this.random = random;
        reset();
    }

    public void reset() {
        score = 0;
        lives = LIVES;
        level = 1;
        over = false;
        dying = 0;
        transition = 0;
        build();
    }

    private void build() {
        wall = new boolean[H][W];
        for (boolean[] row : wall) java.util.Arrays.fill(row, true);
        carve(1, 1);
        // Knock out some extra walls so there are loops to get away round.
        for (int i = 0; i < W * H / 12; i++) {
            int x = 1 + random.nextInt(W - 2);
            int y = 1 + random.nextInt(H - 2);
            if (!wall[y][x]) continue;
            boolean across = !wall[y][x - 1] && !wall[y][x + 1] && wall[y - 1][x] && wall[y + 1][x];
            boolean down = !wall[y - 1][x] && !wall[y + 1][x] && wall[y][x - 1] && wall[y][x + 1];
            if (across || down) wall[y][x] = false;
        }
        orb = new boolean[H][W];
        cell = new boolean[H][W];
        orbsLeft = 0;
        player = new Mover(1, 1);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                if (wall[y][x] || (x == 1 && y == 1)) continue;
                orb[y][x] = true;
                orbsLeft++;
            }
        }
        int[][] corners = {{W - 2, 1}, {1, H - 2}, {W - 2, H - 2}, {W / 2 | 1, H / 2 | 1}};
        for (int[] c : corners) {
            if (orb[c[1]][c[0]]) {
                orb[c[1]][c[0]] = false;
                orbsLeft--;
                cell[c[1]][c[0]] = true;
            }
        }
        drones.clear();
        int[][] spawns = {{W - 2, H - 2}, {W - 2, 1}, {1, H - 2}};
        for (int i = 0; i < DRONES; i++) drones.add(new Mover(spawns[i][0], spawns[i][1]));
        wanted = null;
        frozen = 0;
        total = orbsLeft;
        fruitX = -1;
        fruitY = -1;
        fruitLeft = 0;
        fruitShown = false;
    }

    /** A maze by depth-first carving on the odd tiles. */
    private void carve(int sx, int sy) {
        ArrayDeque<int[]> stack = new ArrayDeque<>();
        wall[sy][sx] = false;
        stack.push(new int[]{sx, sy});
        while (!stack.isEmpty()) {
            int[] c = stack.peek();
            List<Dir> dirs = new ArrayList<>(List.of(Dir.values()));
            Collections.shuffle(dirs, random);
            boolean moved = false;
            for (Dir d : dirs) {
                int nx = c[0] + d.dx * 2;
                int ny = c[1] + d.dy * 2;
                if (nx <= 0 || ny <= 0 || nx >= W - 1 || ny >= H - 1 || !wall[ny][nx]) continue;
                wall[c[1] + d.dy][c[0] + d.dx] = false;
                wall[ny][nx] = false;
                stack.push(new int[]{nx, ny});
                moved = true;
                break;
            }
            if (!moved) stack.pop();
        }
    }

    public void steer(Dir dir) {
        wanted = dir;
    }

    private boolean open(int x, int y) {
        return x >= 0 && y >= 0 && x < W && y < H && !wall[y][x];
    }

    private boolean open(Mover m, Dir d) {
        return d != null && open(m.x + d.dx, m.y + d.dy);
    }

    public void update(float dt) {
        events = 0;
        if (over) return;
        if (dying > 0) {
            dying -= dt;
            if (dying > 0) return;
            dying = 0;
            if (lives <= 0) {
                over = true;
                return;
            }
            player.home();
            for (Mover d : drones) d.home();
            wanted = null;
            return;
        }
        if (transition > 0) {
            transition -= dt;
            if (transition <= 0) {
                transition = 0;
                build();
            }
            return;
        }
        frozen = Math.max(0, frozen - dt);
        if (fruitLeft > 0) {
            fruitLeft -= dt;
            if (fruitLeft <= 0) {
                fruitLeft = 0;
                fruitX = -1;
                fruitY = -1;
                events |= FRUIT_GONE;
            }
        }
        player.timer += dt;
        if (player.timer >= PLAYER_STEP) {
            player.timer -= PLAYER_STEP;
            movePlayer();
            if (transition > 0) return;
        }
        float droneStep = DRONE_STEP * (float) Math.pow(0.9, level - 1);
        if (frozen <= 0) {
            for (Mover drone : drones) {
                drone.timer += dt;
                if (drone.timer < droneStep) continue;
                drone.timer -= droneStep;
                moveDrone(drone);
            }
        }
        checkCatch();
    }

    private void movePlayer() {
        if (open(player, wanted)) player.dir = wanted;
        if (!open(player, player.dir)) {
            player.fromX = player.x;
            player.fromY = player.y;
            return;
        }
        player.moveTo(player.x + player.dir.dx, player.y + player.dir.dy);
        if (orb[player.y][player.x]) {
            orb[player.y][player.x] = false;
            orbsLeft--;
            score += 10;
            events |= ORB;
            if (!fruitShown && orbsLeft <= total / 2) showFruit();
        }
        if (cell[player.y][player.x]) {
            cell[player.y][player.x] = false;
            score += 50;
            frozen = FREEZE;
            events |= CELL;
        }
        if (player.x == fruitX && player.y == fruitY) {
            score += FRUIT_POINTS * level;
            fruitX = -1;
            fruitY = -1;
            fruitLeft = 0;
            events |= FRUIT;
        }
        if (orbsLeft == 0) {
            score += 500;
            level++;
            transition = LEVEL_PAUSE;
            fruitX = -1;
            fruitY = -1;
            fruitLeft = 0;
            events |= LEVEL;
        }
    }

    /** The fruit goes on the open tile nearest the middle, preferring one already cleared of its orb. */
    private void showFruit() {
        fruitShown = true;
        float best = Float.MAX_VALUE;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                if (wall[y][x] || cell[y][x] || (x == player.x && y == player.y)) continue;
                float distance = (float) Math.hypot(x - W / 2, y - H / 2) + (orb[y][x] ? 4 : 0);
                if (distance >= best) continue;
                best = distance;
                fruitX = x;
                fruitY = y;
            }
        }
        if (fruitX < 0) return;
        fruitLeft = FRUIT_TIME;
        events |= FRUIT_SHOWS;
    }

    private void moveDrone(Mover drone) {
        Dir chase = sees(drone);
        Dir next = chase;
        if (next == null) {
            List<Dir> options = new ArrayList<>();
            for (Dir d : Dir.values()) {
                if (open(drone, d) && (drone.dir == null || d != drone.dir.back())) options.add(d);
            }
            if (options.isEmpty() && drone.dir != null) options.add(drone.dir.back());
            if (options.isEmpty()) return;
            next = options.get(random.nextInt(options.size()));
        }
        drone.dir = next;
        drone.moveTo(drone.x + next.dx, drone.y + next.dy);
    }

    /** The way to the player if it is down a clear straight line within sight, else null. */
    Dir sees(Mover drone) {
        for (Dir d : Dir.values()) {
            int x = drone.x;
            int y = drone.y;
            for (int i = 0; i < SIGHT; i++) {
                x += d.dx;
                y += d.dy;
                if (!open(x, y)) break;
                if (x == player.x && y == player.y) return d;
            }
        }
        return null;
    }

    private void checkCatch() {
        if (frozen > 0) return;
        for (Mover drone : drones) {
            boolean same = drone.x == player.x && drone.y == player.y;
            boolean swapped = drone.x == player.fromX && drone.y == player.fromY && drone.fromX == player.x && drone.fromY == player.y;
            if (!same && !swapped) continue;
            lives--;
            dying = DEATH_TIME;
            events |= CAUGHT;
            return;
        }
    }

    /** For tests: a level with no inner walls, so positions are easy to reason about. */
    void openField() {
        for (int y = 1; y < H - 1; y++) {
            for (int x = 1; x < W - 1; x++) {
                if (!wall[y][x]) continue;
                wall[y][x] = false;
                orb[y][x] = true;
                orbsLeft++;
            }
        }
        total = orbsLeft;
    }

    /** For tests: takes away {@code count} orbs from the far corner, as if eaten, without scoring. */
    void takeOrbs(int count) {
        for (int y = H - 1; y >= 0 && count > 0; y--) {
            for (int x = W - 1; x >= 0 && count > 0; x--) {
                if (!orb[y][x]) continue;
                orb[y][x] = false;
                orbsLeft--;
                count--;
            }
        }
    }

    /** For tests. */
    void freezeForTest() {
        frozen = FREEZE;
    }

    /** True when every open tile can be reached from the start. */
    boolean connected() {
        boolean[][] seen = new boolean[H][W];
        ArrayDeque<int[]> todo = new ArrayDeque<>();
        todo.push(new int[]{1, 1});
        seen[1][1] = true;
        int reached = 0;
        while (!todo.isEmpty()) {
            int[] c = todo.pop();
            reached++;
            for (Dir d : Dir.values()) {
                int nx = c[0] + d.dx;
                int ny = c[1] + d.dy;
                if (open(nx, ny) && !seen[ny][nx]) {
                    seen[ny][nx] = true;
                    todo.push(new int[]{nx, ny});
                }
            }
        }
        int floor = 0;
        for (boolean[] row : wall) for (boolean w : row) if (!w) floor++;
        return reached == floor;
    }

    public boolean wall(int x, int y) {
        return wall[y][x];
    }

    public boolean orb(int x, int y) {
        return orb[y][x];
    }

    public boolean cell(int x, int y) {
        return cell[y][x];
    }

    public Mover player() {
        return player;
    }

    public List<Mover> drones() {
        return drones;
    }

    /** How far through its step (0..1) each kind of mover is, for smooth drawing. */
    public float playerProgress() {
        return Math.min(1, player.timer / PLAYER_STEP);
    }

    public float droneProgress(Mover drone) {
        return frozen > 0 ? 1 : Math.min(1, drone.timer / (DRONE_STEP * (float) Math.pow(0.9, level - 1)));
    }

    /** The bonus fruit's tile, x -1 when there is none. */
    public int fruitX() {
        return fruitX;
    }

    public int fruitY() {
        return fruitY;
    }

    public float fruitLeft() {
        return fruitLeft;
    }

    /** Seconds left of the pause after being caught, 0 when playing. */
    public float dying() {
        return dying;
    }

    /** Seconds left before the next maze, 0 when playing. */
    public float transition() {
        return transition;
    }

    /** Whether any of the event flags, such as {@link #ORB}, came up during the last update. */
    public boolean happened(int event) {
        return (events & event) != 0;
    }

    public float frozen() {
        return frozen;
    }

    public int orbsLeft() {
        return orbsLeft;
    }

    public int score() {
        return score;
    }

    public int lives() {
        return lives;
    }

    public int level() {
        return level;
    }

    public boolean over() {
        return over;
    }
}
