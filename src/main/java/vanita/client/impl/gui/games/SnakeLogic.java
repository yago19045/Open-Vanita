package vanita.client.impl.gui.games;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Snake on a {@code width}×{@code height} grid: one step per {@link #step()}, walls and its own body end it. Every
 * {@value #BONUS_EVERY}th fruit brings a golden one for a while, worth {@value #BONUS_POINTS} and two more segments.
 */
public final class SnakeLogic {

    public enum Dir {
        UP(0, -1), DOWN(0, 1), LEFT(-1, 0), RIGHT(1, 0);

        final int dx;
        final int dy;

        Dir(int dx, int dy) {
            this.dx = dx;
            this.dy = dy;
        }

        boolean opposite(Dir other) {
            return dx == -other.dx && dy == -other.dy;
        }
    }

    public record Cell(int x, int y) {
    }

    /** What the last step did, for the screen's effects. */
    public enum Event {
        NONE, ATE, BONUS, BONUS_GONE, DIED
    }

    /** Turns pressed faster than the snake steps wait their turn, up to this many. */
    private static final int QUEUED_TURNS = 2;
    static final int BONUS_EVERY = 5;
    static final int BONUS_POINTS = 5;
    /** Steps the golden fruit stays. */
    static final int BONUS_STEPS = 45;

    private final int width;
    private final int height;
    private final Random random;
    /** Head first. */
    private final ArrayDeque<Cell> body = new ArrayDeque<>();
    private final ArrayDeque<Dir> turns = new ArrayDeque<>();
    private Dir dir;
    private Cell food;
    private Cell bonus;
    private int bonusLeft;
    private int eaten;
    /** Segments still to grow, from a golden fruit. */
    private int pending;
    private Event event = Event.NONE;
    private int score;
    private boolean over;
    private boolean won;

    public SnakeLogic(int width, int height, Random random) {
        this.width = width;
        this.height = height;
        this.random = random;
        reset();
    }

    public void reset() {
        body.clear();
        turns.clear();
        int cx = width / 2;
        int cy = height / 2;
        for (int i = 0; i < 3; i++) body.addLast(new Cell(cx - i, cy));
        dir = Dir.RIGHT;
        score = 0;
        over = false;
        won = false;
        bonus = null;
        eaten = 0;
        pending = 0;
        event = Event.NONE;
        food = freeCell();
    }

    public void turn(Dir next) {
        Dir last = turns.isEmpty() ? dir : turns.peekLast();
        if (turns.size() >= QUEUED_TURNS || next == last || next.opposite(last)) return;
        turns.addLast(next);
    }

    public void step() {
        event = Event.NONE;
        if (over) return;
        if (!turns.isEmpty()) dir = turns.pollFirst();
        Cell head = body.peekFirst();
        Cell next = new Cell(head.x() + dir.dx, head.y() + dir.dy);
        if (next.x() < 0 || next.y() < 0 || next.x() >= width || next.y() >= height) {
            die();
            return;
        }
        boolean eats = next.equals(food);
        boolean golden = next.equals(bonus);
        int growth = pending + (eats ? 1 : 0) + (golden ? 2 : 0);
        // The tail moves out of the way this step, unless the snake grows.
        Iterator<Cell> it = body.iterator();
        for (int i = 0, last = body.size() - 1; it.hasNext(); i++) {
            Cell cell = it.next();
            if (i == last && growth == 0) break;
            if (cell.equals(next)) {
                die();
                return;
            }
        }
        body.addFirst(next);
        if (growth == 0) body.pollLast();
        else pending = growth - 1;
        if (bonus != null && !golden && --bonusLeft <= 0) {
            bonus = null;
            event = Event.BONUS_GONE;
        }
        if (golden) {
            score += BONUS_POINTS;
            bonus = null;
            event = Event.BONUS;
        }
        if (!eats) return;
        score++;
        eaten++;
        event = Event.ATE;
        food = freeCell();
        if (food == null) {
            won = true;
            over = true;
            return;
        }
        if (eaten % BONUS_EVERY == 0 && bonus == null) {
            bonus = freeCell();
            bonusLeft = BONUS_STEPS;
        }
    }

    private void die() {
        over = true;
        event = Event.DIED;
    }

    private Cell freeCell() {
        List<Cell> free = new ArrayList<>();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                Cell cell = new Cell(x, y);
                if (!body.contains(cell) && !cell.equals(food) && !cell.equals(bonus)) free.add(cell);
            }
        }
        return free.isEmpty() ? null : free.get(random.nextInt(free.size()));
    }

    /** For tests: puts the food somewhere known. */
    void placeFood(Cell cell) {
        food = cell;
    }

    /** For tests: a golden fruit somewhere known. */
    void placeBonus(Cell cell) {
        bonus = cell;
        bonusLeft = BONUS_STEPS;
    }

    public Cell bonus() {
        return bonus;
    }

    /** Steps left before the golden fruit goes. */
    public int bonusLeft() {
        return bonusLeft;
    }

    public Dir dir() {
        return dir;
    }

    public Event event() {
        return event;
    }

    /** Head first. */
    public List<Cell> body() {
        return List.copyOf(body);
    }

    public Cell food() {
        return food;
    }

    public int score() {
        return score;
    }

    public boolean over() {
        return over;
    }

    public boolean won() {
        return won;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }
}
