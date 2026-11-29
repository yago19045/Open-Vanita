package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.PongLogic.Event;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PongSpinTest {

    private static final float DT = 1 / 120f;

    /** The ball just about to meet the player's paddle, with the paddle moving down. */
    private static PongLogic hitWhileMoving(int move) {
        PongLogic pong = new PongLogic(new Random(1));
        pong.paddles(PongLogic.H / 2, PongLogic.H / 2);
        pong.place(PongLogic.PADDLE_INSET + PongLogic.PADDLE_W + PongLogic.BALL / 2 + 0.5f, PongLogic.H / 2, -100, 0);
        pong.move(move);
        boolean hit = false;
        for (int i = 0; i < 5 && !hit; i++) {
            pong.update(DT);
            hit = pong.event() == Event.PADDLE;
        }
        assertTrue(hit);
        return pong;
    }

    @Test
    void movingPaddleCurvesTheBall() {
        PongLogic pong = hitWhileMoving(1);
        assertTrue(pong.spin() > 0);
        float vy = pong.vy();
        pong.move(0);
        for (int i = 0; i < 12; i++) pong.update(DT);
        assertTrue(pong.vy() > vy);
    }

    @Test
    void stillPaddleGivesNoSpin() {
        assertEquals(0, hitWhileMoving(0).spin());
    }

    @Test
    void levelsChangeTheComputerSpeed() {
        PongLogic pong = new PongLogic(new Random(1));
        pong.level(0);
        pong.paddles(PongLogic.H / 2, PongLogic.PADDLE_H / 2);
        pong.place(150, PongLogic.H - 5, 50, 0);
        pong.update(0.1f);
        float easy = pong.aiY();
        pong.level(2);
        pong.paddles(PongLogic.H / 2, PongLogic.PADDLE_H / 2);
        pong.place(150, PongLogic.H - 5, 50, 0);
        pong.update(0.1f);
        assertTrue(pong.aiY() > easy);
    }

    @Test
    void pointsAreReported() {
        PongLogic pong = new PongLogic(new Random(1));
        pong.paddles(PongLogic.PADDLE_H / 2, PongLogic.H / 2);
        pong.place(1, PongLogic.H - 5, -200, 0);
        for (int i = 0; i < 10 && pong.event() != Event.AI_SCORES; i++) pong.update(DT);
        assertEquals(Event.AI_SCORES, pong.event());
        assertEquals(1, pong.aiScore());
    }
}
