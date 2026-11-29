package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PongLogicTest {

    private static final float DT = 0.02f;

    @Test
    void ballBouncesOffTheTopWall() {
        PongLogic pong = new PongLogic(new Random(1));
        pong.place(100, 3, 0, -100);
        pong.update(DT);
        assertTrue(pong.vy() > 0);
        assertTrue(pong.ballY() >= PongLogic.BALL / 2);
    }

    @Test
    void playerPaddleSendsTheBallBackFaster() {
        PongLogic pong = new PongLogic(new Random(1));
        pong.paddles(60, 60);
        float face = PongLogic.PADDLE_INSET + PongLogic.PADDLE_W;
        pong.place(face + PongLogic.BALL / 2 + 1, 60, -150, 0);
        pong.update(DT);
        assertTrue(pong.vx() > 0);
        assertTrue(Math.hypot(pong.vx(), pong.vy()) > 150);
    }

    @Test
    void hittingThePaddleEdgeAnglesTheBall() {
        PongLogic pong = new PongLogic(new Random(1));
        pong.paddles(60, 60);
        float face = PongLogic.PADDLE_INSET + PongLogic.PADDLE_W;
        pong.place(face + PongLogic.BALL / 2 + 1, 70, -150, 0);
        pong.update(DT);
        assertTrue(pong.vy() > 0, "below the middle goes down");
    }

    @Test
    void missingScoresForTheComputer() {
        PongLogic pong = new PongLogic(new Random(1));
        pong.paddles(PongLogic.PADDLE_H / 2, 60);
        pong.place(0, 110, -150, 0);
        pong.update(DT);
        assertEquals(1, pong.aiScore());
        assertEquals(0, pong.playerScore());
        assertTrue(pong.serving());
    }

    @Test
    void firstToSevenWins() {
        PongLogic pong = new PongLogic(new Random(1));
        for (int i = 0; i < PongLogic.TARGET; i++) {
            assertFalse(pong.over());
            pong.paddles(60, PongLogic.PADDLE_H / 2);
            pong.place(PongLogic.W + 1, 110, 150, 0);
            pong.update(DT);
        }
        assertTrue(pong.over());
        assertTrue(pong.playerWon());
    }

    @Test
    void playerPaddleStaysOnTheField() {
        PongLogic pong = new PongLogic(new Random(1));
        pong.move(-1);
        for (int i = 0; i < 100; i++) pong.update(DT);
        assertEquals(PongLogic.PADDLE_H / 2, pong.playerY());
    }
}
