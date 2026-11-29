package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.SnakeLogic.Cell;
import vanita.client.impl.gui.games.SnakeLogic.Event;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class SnakeBonusTest {

    @Test
    void goldenFruitScoresMoreAndGrowsTwo() {
        SnakeLogic snake = new SnakeLogic(10, 10, new Random(1));
        snake.placeFood(new Cell(0, 0));
        snake.placeBonus(new Cell(6, 5));
        snake.step();
        assertEquals(Event.BONUS, snake.event());
        assertEquals(SnakeLogic.BONUS_POINTS, snake.score());
        assertEquals(4, snake.body().size());
        snake.step();
        assertEquals(5, snake.body().size());
        snake.step();
        assertEquals(5, snake.body().size());
        assertNull(snake.bonus());
    }

    @Test
    void everyFifthFruitBringsAGoldenOne() {
        SnakeLogic snake = new SnakeLogic(30, 10, new Random(1));
        for (int i = 0; i < SnakeLogic.BONUS_EVERY; i++) {
            Cell head = snake.body().get(0);
            snake.placeFood(new Cell(head.x() + 1, head.y()));
            snake.step();
        }
        assertNotNull(snake.bonus());
    }

    @Test
    void goldenFruitGoesAfterAWhile() {
        SnakeLogic snake = new SnakeLogic(200, 10, new Random(1));
        snake.placeFood(new Cell(0, 0));
        snake.placeBonus(new Cell(0, 9));
        for (int i = 0; i < SnakeLogic.BONUS_STEPS - 1; i++) snake.step();
        assertNotNull(snake.bonus());
        snake.step();
        assertEquals(Event.BONUS_GONE, snake.event());
        assertNull(snake.bonus());
    }

    @Test
    void hittingTheWallIsReported() {
        SnakeLogic snake = new SnakeLogic(8, 8, new Random(1));
        snake.placeFood(new Cell(0, 0));
        for (int i = 0; i < 10 && !snake.over(); i++) snake.step();
        assertEquals(Event.DIED, snake.event());
    }
}
