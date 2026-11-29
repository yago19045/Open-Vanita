package vanita.client.impl.gui.games;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Prism Drop: three-block pieces, each block its own colour, fall into a {@value #W}×{@value #H} well. When a
 * piece lands, full rows clear and so does any group of {@value #GROUP} or more same-coloured blocks touching side
 * by side; loose blocks then drop straight down, which can set off another clear, worth more each time. A piece
 * can be put aside once per turn and brought back later; every {@value #LEVEL_BLOCKS} blocks cleared is a level,
 * faster and worth more.
 * <p>
 * Online, both players get the same pieces from one seed, and clearing full rows sends the other grey rows with a
 * hole ({@link #garbageFor}), pushed in from the bottom after their next piece lands; grey makes no colour group.
 */
public final class PrismLogic {

    public static final int W = 8;
    public static final int H = 16;
    public static final int COLORS = 4;
    static final int GROUP = 4;
    static final int LEVEL_BLOCKS = 24;
    /** The grey of garbage rows, after the four colours. */
    static final int GARBAGE = COLORS + 1;
    /** The most garbage one landing sends. */
    static final int MAX_GARBAGE = 4;

    /** The two shapes, as offsets from the block they turn around. */
    private static final int[][][] SHAPES = {
            {{-1, 0}, {0, 0}, {1, 0}},
            {{0, -1}, {0, 0}, {1, 0}},
    };

    public record Block(int x, int y, int color) {
    }

    private final Random random;
    /** Where the holes of incoming garbage go: apart from {@link #random}, so both players keep the same pieces. */
    private final Random holes;
    /** Garbage this well has earned and not handed over yet, and garbage on its way in. */
    private int garbageOut;
    private int garbageIn;
    /** [y][x], 0 for empty, else a colour 1..COLORS. */
    private final int[][] grid = new int[H][W];
    private int[][] shape;
    private int[] colors;
    private int px;
    private int py;
    private int[][] nextShape;
    private int[] nextColors;
    /** The piece put aside, or null; only one swap per piece. */
    private int[][] heldShape;
    private int[] heldColors;
    private boolean canHold;
    private int pieces;
    /** What each round of the last landing's clears took away, in order, as they were before falling. */
    private final List<List<Block>> clears = new ArrayList<>();
    private int score;
    private int cleared;
    private int lastChain;
    private boolean over;

    public PrismLogic(Random random) {
        this(random, new Random());
    }

    /** The pieces dealt from {@code seed}: two wells with one seed get the same ones. */
    public PrismLogic(long seed) {
        this(new Random(seed), new Random(~seed));
    }

    private PrismLogic(Random random, Random holes) {
        this.random = random;
        this.holes = holes;
        reset();
    }

    public void reset() {
        for (int[] row : grid) java.util.Arrays.fill(row, 0);
        score = 0;
        cleared = 0;
        lastChain = 0;
        over = false;
        heldShape = null;
        heldColors = null;
        pieces = 0;
        garbageOut = 0;
        garbageIn = 0;
        clears.clear();
        rollNext();
        spawn();
    }

    private void rollNext() {
        int[][] base = SHAPES[random.nextInt(SHAPES.length)];
        nextShape = new int[3][];
        for (int i = 0; i < 3; i++) nextShape[i] = base[i].clone();
        nextColors = new int[3];
        for (int i = 0; i < 3; i++) nextColors[i] = 1 + random.nextInt(COLORS);
    }

    private void spawn() {
        shape = nextShape;
        colors = nextColors;
        rollNext();
        px = W / 2 - 1;
        py = 1;
        canHold = true;
        if (!fits(shape, px, py)) over = true;
    }

    /**
     * Puts the piece aside and brings back the one put aside before, or the next one the first time; once per
     * piece, and only if the incoming one has room at the top. True if it swapped.
     */
    public boolean hold() {
        if (over || !canHold) return false;
        boolean first = heldShape == null;
        int[][] inShape = first ? nextShape : heldShape;
        int[] inColors = first ? nextColors : heldColors;
        if (!fits(inShape, W / 2 - 1, 1)) return false;
        heldShape = shape;
        heldColors = colors;
        if (first) rollNext();
        shape = inShape;
        colors = inColors;
        px = W / 2 - 1;
        py = 1;
        canHold = false;
        return true;
    }

    private boolean fits(int[][] cells, int x, int y) {
        for (int[] c : cells) {
            int cx = x + c[0];
            int cy = y + c[1];
            if (cx < 0 || cx >= W || cy >= H) return false;
            if (cy >= 0 && grid[cy][cx] != 0) return false;
        }
        return true;
    }

    public boolean move(int dx) {
        if (over || !fits(shape, px + dx, py)) return false;
        px += dx;
        return true;
    }

    /** A quarter turn clockwise, nudged one step sideways if a wall is in the way. */
    public void rotate() {
        if (over) return;
        int[][] turned = new int[3][];
        for (int i = 0; i < 3; i++) turned[i] = new int[]{-shape[i][1], shape[i][0]};
        for (int dx : new int[]{0, -1, 1}) {
            if (fits(turned, px + dx, py)) {
                shape = turned;
                px += dx;
                return;
            }
        }
    }

    /** Swaps the piece's colours round, so a colour can be put where it is needed. */
    public void cycleColors() {
        if (over) return;
        int last = colors[2];
        colors[2] = colors[1];
        colors[1] = colors[0];
        colors[0] = last;
    }

    /** One row down, or lands; true if it moved. */
    public boolean step() {
        if (over) return false;
        if (fits(shape, px, py + 1)) {
            py++;
            return true;
        }
        lock();
        return false;
    }

    public void drop() {
        while (!over && step()) {
            score++;
        }
    }

    private void lock() {
        pieces++;
        for (int i = 0; i < 3; i++) {
            int cy = py + shape[i][1];
            if (cy < 0) {
                over = true;
                return;
            }
            grid[cy][px + shape[i][0]] = colors[i];
        }
        resolve();
        if (garbageIn > 0) {
            // what the opponent sent comes in under the stack once this piece's clears are done
            int rows = garbageIn;
            garbageIn = 0;
            addGarbage(rows, holes.nextInt(W));
            if (over) return;
        }
        spawn();
    }

    /** Clears, lets the rest fall, and again while anything clears; full rows and chains earn garbage. */
    void resolve() {
        lastChain = 0;
        clears.clear();
        int rows = 0;
        while (true) {
            boolean[][] gone = new boolean[H][W];
            int count = 0;
            for (int y = 0; y < H; y++) {
                boolean full = true;
                for (int x = 0; x < W; x++) full &= grid[y][x] != 0;
                if (full) {
                    rows++;
                    for (int x = 0; x < W; x++) gone[y][x] = true;
                }
            }
            boolean[][] seen = new boolean[H][W];
            for (int y = 0; y < H; y++) {
                for (int x = 0; x < W; x++) {
                    // grey only goes with a full row
                    if (grid[y][x] == 0 || grid[y][x] == GARBAGE || seen[y][x]) continue;
                    List<int[]> group = flood(x, y, seen);
                    if (group.size() >= GROUP) for (int[] c : group) gone[c[1]][c[0]] = true;
                }
            }
            List<Block> round = new ArrayList<>();
            for (int y = 0; y < H; y++) {
                for (int x = 0; x < W; x++) {
                    if (!gone[y][x]) continue;
                    round.add(new Block(x, y, grid[y][x]));
                    grid[y][x] = 0;
                    count++;
                }
            }
            if (count == 0) {
                garbageOut += garbageFor(lastChain, rows);
                return;
            }
            clears.add(round);
            lastChain++;
            score += count * 10 * lastChain * level();
            cleared += count;
            collapse();
        }
    }

    /** Rows of garbage a landing sends: one per full row cleared, and one more per round of a chain after the first. */
    static int garbageFor(int chain, int rows) {
        return Math.min(MAX_GARBAGE, rows + Math.max(0, chain - 1));
    }

    /** The garbage earned since the last call, to send. */
    public int takeGarbage() {
        int out = garbageOut;
        garbageOut = 0;
        return out;
    }

    /** Garbage the opponent sent: it comes in after the next piece lands. */
    public void queueGarbage(int rows) {
        garbageIn = Math.min(H, garbageIn + rows);
    }

    /** Rows of garbage on their way in. */
    public int garbageIn() {
        return garbageIn;
    }

    /** {@code rows} grey rows pushed in from the bottom, each with a hole at {@code hole}; a block pushed out ends it. */
    void addGarbage(int rows, int hole) {
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < W; x++) if (grid[y][x] != 0) over = true;
        }
        for (int y = 0; y < H - rows; y++) System.arraycopy(grid[y + rows], 0, grid[y], 0, W);
        for (int y = Math.max(0, H - rows); y < H; y++) {
            for (int x = 0; x < W; x++) grid[y][x] = x == hole ? 0 : GARBAGE;
        }
    }

    /** Each row as a bit mask of its filled cells (bit x for column x), top row first: the well the opponent sees. */
    public int[] rowMasks() {
        int[] out = new int[H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) if (grid[y][x] != 0) out[y] |= 1 << x;
        }
        return out;
    }

    private List<int[]> flood(int sx, int sy, boolean[][] seen) {
        int color = grid[sy][sx];
        List<int[]> out = new ArrayList<>();
        java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
        todo.push(new int[]{sx, sy});
        seen[sy][sx] = true;
        while (!todo.isEmpty()) {
            int[] c = todo.pop();
            out.add(c);
            int[][] around = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] d : around) {
                int nx = c[0] + d[0];
                int ny = c[1] + d[1];
                if (nx < 0 || ny < 0 || nx >= W || ny >= H || seen[ny][nx] || grid[ny][nx] != color) continue;
                seen[ny][nx] = true;
                todo.push(new int[]{nx, ny});
            }
        }
        return out;
    }

    /** Every block falls straight down as far as it can. */
    private void collapse() {
        for (int x = 0; x < W; x++) {
            int write = H - 1;
            for (int y = H - 1; y >= 0; y--) {
                if (grid[y][x] == 0) continue;
                int c = grid[y][x];
                grid[y][x] = 0;
                grid[write--][x] = c;
            }
        }
    }

    /** Seconds per row: each level a little faster. */
    public float interval() {
        return Math.max(0.1f, 0.7f * (float) Math.pow(0.86, level() - 1));
    }

    public int level() {
        return 1 + cleared / LEVEL_BLOCKS;
    }

    /** For tests. */
    void set(int x, int y, int color) {
        grid[y][x] = color;
    }

    public int at(int x, int y) {
        return grid[y][x];
    }

    public List<Block> piece() {
        List<Block> out = new ArrayList<>();
        for (int i = 0; i < 3; i++) out.add(new Block(px + shape[i][0], py + shape[i][1], colors[i]));
        return out;
    }

    /** Where the piece would land. */
    public List<Block> ghost() {
        int y = py;
        while (fits(shape, px, y + 1)) y++;
        List<Block> out = new ArrayList<>();
        for (int i = 0; i < 3; i++) out.add(new Block(px + shape[i][0], y + shape[i][1], colors[i]));
        return out;
    }

    public List<Block> next() {
        List<Block> out = new ArrayList<>();
        for (int i = 0; i < 3; i++) out.add(new Block(nextShape[i][0], nextShape[i][1], nextColors[i]));
        return out;
    }

    /** The piece put aside, around (0, 0) as in {@link #next}, or empty. */
    public List<Block> held() {
        List<Block> out = new ArrayList<>();
        if (heldShape == null) return out;
        for (int i = 0; i < 3; i++) out.add(new Block(heldShape[i][0], heldShape[i][1], heldColors[i]));
        return out;
    }

    public boolean canHold() {
        return canHold;
    }

    /** How many pieces have landed, so the screen can tell when one does. */
    public int pieces() {
        return pieces;
    }

    public List<List<Block>> clears() {
        return clears;
    }

    public int score() {
        return score;
    }

    public int cleared() {
        return cleared;
    }

    public int lastChain() {
        return lastChain;
    }

    public boolean over() {
        return over;
    }
}
