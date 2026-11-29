package vanita.client.impl.gui.games;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Minesweeper. The mines go down on the first reveal, never on that cell or around it, so the game always opens
 * with an empty patch. Revealing a number whose flags are all placed opens its other neighbours. A right click
 * cycles a closed cell through flag, question mark and nothing; a question mark is only a note and does not block.
 */
public final class MinesLogic {

    public enum Difficulty {
        EASY(9, 9, 10), MEDIUM(16, 16, 40), HARD(30, 16, 99);

        public final int width;
        public final int height;
        public final int mines;

        Difficulty(int width, int height, int mines) {
            this.width = width;
            this.height = height;
            this.mines = mines;
        }
    }

    private final Random random;
    private Difficulty difficulty;
    private int width;
    private int height;
    private int mines;
    private boolean[] mine;
    private boolean[] open;
    private boolean[] flag;
    private boolean[] question;
    private int[] around;
    /** How many steps from where it was opened each cell is, so the screen can let a clearing ripple out. */
    private int[] depth;
    private boolean placed;
    private boolean over;
    private boolean won;
    private int opened;
    private int flags;
    private int exploded;
    private float elapsed;

    public MinesLogic(Difficulty difficulty, Random random) {
        this.random = random;
        reset(difficulty);
    }

    public void reset(Difficulty next) {
        difficulty = next;
        width = next.width;
        height = next.height;
        mines = next.mines;
        int cells = width * height;
        mine = new boolean[cells];
        open = new boolean[cells];
        flag = new boolean[cells];
        question = new boolean[cells];
        around = new int[cells];
        depth = new int[cells];
        placed = false;
        over = false;
        won = false;
        opened = 0;
        flags = 0;
        exploded = -1;
        elapsed = 0;
    }

    /** The clock runs from the first reveal until the game ends. */
    public void tick(float dt) {
        if (placed && !over) elapsed += dt;
    }

    public void reveal(int x, int y) {
        if (over || !inside(x, y)) return;
        int i = index(x, y);
        if (flag[i]) return;
        if (open[i]) {
            chord(x, y);
            return;
        }
        if (!placed) place(x, y);
        open(i);
    }

    public void toggleFlag(int x, int y) {
        if (over || !placed || !inside(x, y)) return;
        int i = index(x, y);
        if (open[i]) return;
        if (flag[i]) {
            flag[i] = false;
            flags--;
            question[i] = true;
        } else if (question[i]) {
            question[i] = false;
        } else {
            flag[i] = true;
            flags++;
        }
    }

    private void chord(int x, int y) {
        int i = index(x, y);
        if (around[i] == 0) return;
        int flagged = 0;
        for (int n : neighbours(x, y)) if (flag[n]) flagged++;
        if (flagged != around[i]) return;
        for (int n : neighbours(x, y)) {
            if (!flag[n] && !open[n]) open(n);
            if (over) return;
        }
    }

    private void open(int start) {
        if (mine[start]) {
            open[start] = true;
            exploded = start;
            over = true;
            // The other mines are counted out from the one that went off, for the chain on screen.
            int ex = start % width;
            int ey = start / width;
            for (int i = 0; i < mine.length; i++) {
                if (!mine[i]) continue;
                open[i] = true;
                depth[i] = Math.max(Math.abs(i % width - ex), Math.abs(i / width - ey));
            }
            return;
        }
        // Breadth first, so depth grows ring by ring from the cell clicked.
        ArrayDeque<Integer> todo = new ArrayDeque<>();
        todo.add(start);
        depth[start] = 0;
        boolean[] queued = new boolean[open.length];
        queued[start] = true;
        while (!todo.isEmpty()) {
            int i = todo.poll();
            if (open[i] || flag[i]) continue;
            open[i] = true;
            question[i] = false;
            opened++;
            if (around[i] != 0) continue;
            for (int n : neighbours(i % width, i / width)) {
                if (open[n] || flag[n] || queued[n]) continue;
                queued[n] = true;
                depth[n] = depth[i] + 1;
                todo.add(n);
            }
        }
        if (opened == width * height - mines) {
            won = true;
            over = true;
            for (int i = 0; i < mine.length; i++) {
                if (mine[i] && !flag[i]) {
                    flag[i] = true;
                    question[i] = false;
                    flags++;
                }
            }
        }
    }

    private void place(int sx, int sy) {
        List<Integer> spots = new ArrayList<>();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (Math.abs(x - sx) > 1 || Math.abs(y - sy) > 1) spots.add(index(x, y));
            }
        }
        Collections.shuffle(spots, random);
        int[] chosen = new int[mines];
        for (int k = 0; k < mines; k++) chosen[k] = spots.get(k);
        setMines(chosen);
    }

    /** For tests: the mines at exactly these cells, as if placed by the first reveal. */
    void setMines(int... cells) {
        mines = cells.length;
        for (int i : cells) mine[i] = true;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int count = 0;
                for (int n : neighbours(x, y)) if (mine[n]) count++;
                around[index(x, y)] = count;
            }
        }
        placed = true;
    }

    private List<Integer> neighbours(int x, int y) {
        List<Integer> out = new ArrayList<>(8);
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                if ((dx != 0 || dy != 0) && inside(x + dx, y + dy)) out.add(index(x + dx, y + dy));
            }
        }
        return out;
    }

    private boolean inside(int x, int y) {
        return x >= 0 && y >= 0 && x < width && y < height;
    }

    public int index(int x, int y) {
        return y * width + x;
    }

    public Difficulty difficulty() {
        return difficulty;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public boolean isOpen(int x, int y) {
        return open[index(x, y)];
    }

    public boolean isFlag(int x, int y) {
        return flag[index(x, y)];
    }

    public boolean isQuestion(int x, int y) {
        return question[index(x, y)];
    }

    /** Steps from where the reveal that opened it began (or from the exploded mine, for mines). */
    public int depth(int x, int y) {
        return depth[index(x, y)];
    }

    public boolean isMine(int x, int y) {
        return mine[index(x, y)];
    }

    public int around(int x, int y) {
        return around[index(x, y)];
    }

    public boolean exploded(int x, int y) {
        return exploded == index(x, y);
    }

    public int minesLeft() {
        return mines - flags;
    }

    public boolean started() {
        return placed;
    }

    public boolean over() {
        return over;
    }

    public boolean won() {
        return won;
    }

    public float elapsed() {
        return elapsed;
    }
}
