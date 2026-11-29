package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PinballLogicTest {

    @Test
    void ballWaitsInTheLaneUntilLaunched() {
        PinballLogic pinball = new PinballLogic(new Random(1));
        for (int i = 0; i < 50; i++) pinball.update(0.02f);
        assertTrue(pinball.inLane());
        pinball.launch();
        pinball.update(0.1f);
        assertTrue(pinball.vy() < 0);
        // It leaves the lane at the top and comes into play.
        for (int i = 0; i < 100; i++) pinball.update(0.01f);
        assertFalse(pinball.inLane());
    }

    @Test
    void bumperScoresAndThrowsTheBallOff() {
        PinballLogic pinball = new PinballLogic(new Random(1));
        PinballLogic.Bumper b = PinballLogic.BUMPERS.get(2);
        pinball.place(b.x(), b.y() - b.r() - PinballLogic.BALL_R - 1, 0, 80);
        pinball.update(0.03f);
        assertEquals(100, pinball.score());
        assertTrue(pinball.vy() < -100);
    }

    @Test
    void drainingLosesABall() {
        PinballLogic pinball = new PinballLogic(new Random(1));
        pinball.place(55, PinballLogic.H - 2, 0, 200);
        pinball.update(0.1f);
        assertEquals(PinballLogic.BALLS - 1, pinball.ballsLeft());
        assertTrue(pinball.inLane());
    }

    @Test
    void threeDrainsEndTheGame() {
        PinballLogic pinball = new PinballLogic(new Random(1));
        for (int i = 0; i < PinballLogic.BALLS; i++) {
            pinball.place(55, PinballLogic.H - 2, 0, 200);
            pinball.update(0.1f);
        }
        assertTrue(pinball.over());
    }

    @Test
    void flipperSendsTheBallUp() {
        PinballLogic pinball = new PinballLogic(new Random(1));
        PinballLogic.Flipper f = pinball.left;
        // Resting on the middle of the left flipper.
        float mx = (f.px + f.tipX()) / 2;
        float my = (f.py + f.tipY()) / 2 - PinballLogic.BALL_R - PinballLogic.FLIPPER_R;
        pinball.place(mx, my, 0, 0);
        pinball.flip(true, false);
        pinball.update(0.05f);
        assertTrue(pinball.vy() < -100, "vy " + pinball.vy());
    }

    @Test
    void allRolloversRaiseTheMultiplier() {
        PinballLogic pinball = new PinballLogic(new Random(1));
        for (float x : PinballLogic.ROLLOVER_X) {
            pinball.place(x, PinballLogic.ROLLOVER_Y, 0, 0);
            pinball.update(PinballLogic.STEP);
            pinball.place(x, 40, 0, 0);
            pinball.update(PinballLogic.STEP);
        }
        assertEquals(2, pinball.multiplier());
    }
}
