package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PongRemoteTest {
    private static PongLogic remote() {
        PongLogic pong = new PongLogic(new Random(1));
        pong.remote(true);
        return pong;
    }

    /** The ball just short of the right paddle's face, heading into it at {@code y}. */
    private static void atTheRightPaddle(PongLogic pong, float y) {
        float face = PongLogic.W - PongLogic.PADDLE_INSET - PongLogic.PADDLE_W;
        pong.place(face - PongLogic.BALL / 2 - 0.5f, y, 100, 0);
    }

    @Test
    void aRemotePaddleStaysWhereItWasPut() {
        PongLogic pong = remote();
        pong.opponentPaddle(30);
        pong.place(100, 100, 50, 0);
        for (int i = 0; i < 60; i++) pong.update(1 / 60f);
        assertEquals(30, pong.aiY());
    }

    @Test
    void aRemotePaddleIsKeptOnTheField() {
        PongLogic pong = remote();
        pong.opponentPaddle(-50);
        assertEquals(PongLogic.PADDLE_H / 2, pong.aiY());
        pong.opponentPaddle(500);
        assertEquals(PongLogic.H - PongLogic.PADDLE_H / 2, pong.aiY());
    }

    @Test
    void aMovingRemotePaddleCurvesTheBall() {
        PongLogic pong = remote();
        pong.opponentPaddle(60);
        pong.opponentPaddle(62);
        atTheRightPaddle(pong, 62);
        pong.update(1 / 60f);
        assertEquals(PongLogic.Event.PADDLE, pong.event());
        assertEquals(PongLogic.SPIN, pong.spin());
    }

    @Test
    void aRemotePaddleThatStoppedGivesNoCurve() {
        PongLogic pong = remote();
        pong.opponentPaddle(60);
        pong.opponentPaddle(62);
        pong.place(50, 62, -1, 0);
        for (int i = 0; i < 12; i++) pong.update(1 / 60f);
        atTheRightPaddle(pong, 62);
        pong.update(1 / 60f);
        assertEquals(PongLogic.Event.PADDLE, pong.event());
        assertEquals(0, pong.spin());
    }
}
