package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.PoolLogic.Ball;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PoolBallInHandTest {

    @Test
    void aFoulGivesTheOtherPlayerBallInHand() {
        PoolLogic pool = new PoolLogic(new Random(1));
        pool.resolve(-1, false);
        assertEquals(1, pool.turn());
        assertTrue(pool.inHand());
    }

    @Test
    void aScratchGivesBallInHandWithTheCueBallBackOnTheTable() {
        PoolLogic pool = new PoolLogic(new Random(1));
        pool.resolve(1, true);
        assertTrue(pool.inHand());
        assertFalse(pool.ball(0).pocketed);
    }

    @Test
    void aCleanShotGivesNoBallInHand() {
        PoolLogic pool = new PoolLogic(new Random(1));
        pool.resolve(1, false, 1);
        assertEquals(0, pool.turn());
        assertFalse(pool.inHand());
    }

    @Test
    void theCueBallOnlyGoesWhereItFits() {
        PoolLogic pool = new PoolLogic(new Random(1));
        pool.resolve(-1, false);
        Ball one = pool.ball(1);
        assertFalse(pool.place(one.x, one.y));
        assertFalse(pool.place(-5, PoolLogic.H / 2));
        assertFalse(pool.place(PoolLogic.R + 0.5f, PoolLogic.R + 0.5f));
        assertTrue(pool.place(30, 50));
        assertEquals(30, pool.ball(0).x);
        assertEquals(50, pool.ball(0).y);
    }

    @Test
    void withoutBallInHandTheCueBallStaysPut() {
        PoolLogic pool = new PoolLogic(new Random(1));
        assertFalse(pool.place(30, 50));
        assertEquals(PoolLogic.HEAD_X, pool.ball(0).x);
    }

    @Test
    void shootingEndsBallInHand() {
        PoolLogic pool = new PoolLogic(new Random(1));
        pool.resolve(-1, false);
        pool.place(30, 50);
        pool.shoot(0, 0.5f);
        assertFalse(pool.inHand());
    }

    @Test
    void theComputerPutsTheCueBallSomewhereLegal() {
        PoolLogic pool = new PoolLogic(new Random(1));
        pool.resolve(-1, false);
        pool.aiPlace();
        Ball cue = pool.ball(0);
        assertTrue(pool.canPlace(cue.x, cue.y));
    }

    @Test
    void knocksAreReportedForTheSounds() {
        PoolLogic pool = new PoolLogic(new Random(1));
        pool.shoot(0, 1);
        float hardest = 0;
        for (int i = 0; i < 120; i++) {
            pool.update(1 / 60f);
            hardest = Math.max(hardest, pool.impact());
        }
        assertTrue(hardest > 0);
    }
}
