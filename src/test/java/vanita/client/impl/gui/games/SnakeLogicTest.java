package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.SnakeLogic.Cell;
import vanita.client.impl.gui.games.SnakeLogic.Dir;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SnakeLogicTest {

    private static SnakeLogic snake() {
        SnakeLogic snake = new SnakeLogic(10, 10, new Random(1));
        snake.placeFood(new Cell(0, 0));
        return snake;
    }

    @Test
    void startsInTheMiddleHeadingRight() {
        SnakeLogic snake = snake();
        assertEquals(new Cell(5, 5), snake.body().get(0));
        assertEquals(3, snake.body().size());
        snake.step();
        assertEquals(new Cell(6, 5), snake.body().get(0));
        assertEquals(3, snake.body().size());
    }

    @Test
    void eatingGrowsAndScores() {
        SnakeLogic snake = snake();
        snake.placeFood(new Cell(6, 5));
        snake.step();
        assertEquals(1, snake.score());
        assertEquals(4, snake.body().size());
        assertNotEquals(new Cell(6, 5), snake.food());
    }

    @Test
    void cannotTurnBackOnItself() {
        SnakeLogic snake = snake();
        snake.turn(Dir.LEFT);
        snake.step();
        assertEquals(new Cell(6, 5), snake.body().get(0));
        assertFalse(snake.over());
    }

    @Test
    void quickTurnsAreQueued() {
        SnakeLogic snake = snake();
        snake.turn(Dir.UP);
        snake.turn(Dir.LEFT);
        snake.step();
        assertEquals(new Cell(5, 4), snake.body().get(0));
        snake.step();
        assertEquals(new Cell(4, 4), snake.body().get(0));
    }

    @Test
    void hittingTheWallEndsIt() {
        SnakeLogic snake = snake();
        for (int i = 0; i < 4; i++) snake.step();
        assertFalse(snake.over());
        snake.step();
        assertTrue(snake.over());
    }

    @Test
    void hittingItselfEndsIt() {
        SnakeLogic snake = snake();
        for (int i = 0; i < 2; i++) {
            snake.placeFood(new Cell(6 + i, 5));
            snake.step();
        }
        // Length 5 now; a tight loop runs into the body.
        snake.turn(Dir.UP);
        snake.step();
        snake.turn(Dir.LEFT);
        snake.step();
        snake.turn(Dir.DOWN);
        snake.step();
        assertTrue(snake.over());
    }

    @Test
    void followingTheTailIsAllowed() {
        SnakeLogic snake = new SnakeLogic(10, 10, new Random(1));
        snake.placeFood(new Cell(6, 5));
        snake.step();
        snake.placeFood(new Cell(0, 0));
        // Length 4: going round a 2x2 square steps onto the cell the tail leaves.
        snake.turn(Dir.UP);
        snake.step();
        snake.turn(Dir.LEFT);
        snake.step();
        snake.turn(Dir.DOWN);
        snake.step();
        assertFalse(snake.over());
    }
}
