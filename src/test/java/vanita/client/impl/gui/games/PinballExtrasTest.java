package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.PinballLogic.Wall;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PinballExtrasTest {

    /** The launch speed after holding the plunger for {@code seconds}. */
    private static float launchAfter(float seconds) {
        PinballLogic pinball = new PinballLogic(new Random(1));
        pinball.update(0.1f);
        pinball.pull(true);
        for (float t = 0; t < seconds; t += 0.01f) pinball.update(0.01f);
        pinball.pull(false);
        pinball.update(PinballLogic.STEP);
        assertTrue(pinball.happened(PinballLogic.LAUNCHED));
        return -pinball.vy();
    }

    @Test
    void holdingThePlungerLongerLaunchesHarder() {
        float tap = launchAfter(0.05f);
        float full = launchAfter(1.5f);
        assertTrue(full > tap + 20, tap + " vs " + full);
    }

    @Test
    void theBallWaitsWhileThePlungerIsHeld() {
        PinballLogic pinball = new PinballLogic(new Random(1));
        pinball.pull(true);
        for (int i = 0; i < 50; i++) pinball.update(0.02f);
        assertTrue(pinball.resting());
        assertEquals(1, pinball.plunger());
    }

    @Test
    void aBallLostRightAfterLaunchComesBackOnce() {
        PinballLogic pinball = new PinballLogic(new Random(1));
        pinball.launch();
        pinball.place(55, PinballLogic.H - 2, 0, 200);
        pinball.update(0.1f);
        assertEquals(PinballLogic.BALLS, pinball.ballsLeft());
        assertTrue(pinball.inLane());
        // The second launch of the same ball has no save.
        pinball.launch();
        pinball.place(55, PinballLogic.H - 2, 0, 200);
        pinball.update(0.1f);
        assertEquals(PinballLogic.BALLS - 1, pinball.ballsLeft());
    }

    @Test
    void theSaveRunsOut() {
        PinballLogic pinball = new PinballLogic(new Random(1));
        pinball.launch();
        for (float t = 0; t < PinballLogic.BALL_SAVE + 0.5f; t += 0.05f) {
            pinball.place(55, 100, 0, 0);
            pinball.update(0.05f);
        }
        assertEquals(0, pinball.save());
        pinball.place(55, PinballLogic.H - 2, 0, 200);
        pinball.update(0.1f);
        assertEquals(PinballLogic.BALLS - 1, pinball.ballsLeft());
    }

    private static void hitTarget(PinballLogic pinball, int i) {
        Wall t = PinballLogic.TARGETS.get(i);
        pinball.place((t.x1() + t.x2()) / 2, t.y1() + PinballLogic.BALL_R + 1, 0, -150);
        pinball.update(0.02f);
    }

    @Test
    void aHitTargetDropsAndTheWholeBankPaysABonus() {
        PinballLogic pinball = new PinballLogic(new Random(1));
        hitTarget(pinball, 0);
        assertTrue(pinball.dropped(0));
        assertTrue(pinball.happened(PinballLogic.TARGET));
        assertEquals(PinballLogic.TARGET_POINTS, pinball.score());
        hitTarget(pinball, 1);
        hitTarget(pinball, 2);
        assertTrue(pinball.happened(PinballLogic.TARGET_BANK));
        assertFalse(pinball.dropped(0));
        assertEquals(3 * PinballLogic.TARGET_POINTS + PinballLogic.TARGET_BONUS, pinball.score());
    }

    @Test
    void aDroppedTargetLetsTheBallThrough() {
        PinballLogic pinball = new PinballLogic(new Random(1));
        hitTarget(pinball, 0);
        hitTarget(pinball, 0);
        assertTrue(pinball.vy() < 0);
        assertEquals(PinballLogic.TARGET_POINTS, pinball.score());
    }

    @Test
    void aBigScoreEarnsAnExtraBall() {
        PinballLogic pinball = new PinballLogic(new Random(1));
        pinball.award(PinballLogic.EXTRA_BALL - 1);
        assertEquals(PinballLogic.BALLS, pinball.ballsLeft());
        pinball.award(1);
        assertEquals(PinballLogic.BALLS + 1, pinball.ballsLeft());
        pinball.award(PinballLogic.EXTRA_STEP - 1);
        assertEquals(PinballLogic.BALLS + 1, pinball.ballsLeft());
        pinball.award(1);
        assertEquals(PinballLogic.BALLS + 2, pinball.ballsLeft());
    }
}
