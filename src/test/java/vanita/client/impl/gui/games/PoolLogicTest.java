package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.PoolLogic.Ball;
import vanita.client.impl.gui.games.PoolLogic.Group;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PoolLogicTest {

    /** Only the cue ball and {@code keep} on the table, the rest already potted. */
    private static PoolLogic table(int... keep) {
        PoolLogic pool = new PoolLogic(new Random(1));
        for (int n = 1; n <= 15; n++) pool.ball(n).pocketed = true;
        for (int n : keep) pool.ball(n).pocketed = false;
        return pool;
    }

    @Test
    void straightHitStopsTheCueAndSendsTheBall() {
        PoolLogic pool = table(3);
        Ball cue = pool.ball(0);
        Ball three = pool.ball(3);
        cue.x = 60;
        cue.y = 50;
        three.x = 80;
        three.y = 50;
        pool.shoot(0, 0.3f);
        for (int i = 0; i < 20; i++) pool.update(0.01f);
        assertTrue(three.vx > 0);
        assertTrue(Math.abs(cue.vx) < three.vx * 0.1f);
    }

    @Test
    void ballsRollToAStopAndTheShotEnds() {
        PoolLogic pool = table(3);
        pool.ball(3).x = 150;
        pool.ball(3).y = 20;
        pool.ball(0).x = 50;
        pool.ball(0).y = 50;
        pool.shoot((float) Math.PI / 2, 0.2f);
        for (int i = 0; i < 1000 && pool.moving(); i++) pool.update(0.02f);
        assertFalse(pool.moving());
        // Nothing was hit: a foul, the computer's turn.
        assertEquals(1, pool.turn());
    }

    @Test
    void ballRollingIntoAPocketGoesDown() {
        PoolLogic pool = table(3);
        Ball three = pool.ball(3);
        three.x = 190;
        three.y = 90;
        three.vx = 80;
        three.vy = 80;
        Ball cue = pool.ball(0);
        cue.x = 50;
        cue.y = 50;
        pool.shoot(0, 0);
        three.vx = 80;
        three.vy = 80;
        for (int i = 0; i < 100 && pool.moving(); i++) pool.update(0.02f);
        assertTrue(three.pocketed);
    }

    @Test
    void firstCleanPotSetsTheGroupsAndKeepsTheTurn() {
        PoolLogic pool = new PoolLogic(new Random(1));
        pool.resolve(3, false, 3);
        assertEquals(Group.SOLIDS, pool.group(0));
        assertEquals(Group.STRIPES, pool.group(1));
        assertEquals(0, pool.turn());
    }

    @Test
    void scratchPassesTheTurnAndBringsTheCueBack() {
        PoolLogic pool = new PoolLogic(new Random(1));
        pool.resolve(3, true, 3);
        assertEquals(1, pool.turn());
        assertEquals(Group.NONE, pool.group(0));
        assertFalse(pool.ball(0).pocketed);
    }

    @Test
    void hittingTheOtherGroupFirstIsAFoul() {
        PoolLogic pool = new PoolLogic(new Random(1));
        pool.resolve(3, false, 3);
        pool.resolve(10, false, 1);
        assertEquals(1, pool.turn());
    }

    @Test
    void earlyEightLoses() {
        PoolLogic pool = new PoolLogic(new Random(1));
        pool.resolve(3, false, 3);
        pool.resolve(1, false, 8);
        assertTrue(pool.over());
        assertEquals(1, pool.winner());
    }

    @Test
    void eightAfterClearingWins() {
        PoolLogic pool = new PoolLogic(new Random(1));
        pool.resolve(1, false, 1, 2, 3, 4, 5, 6, 7);
        assertEquals(0, pool.turn());
        assertEquals(0, pool.remaining(Group.SOLIDS));
        pool.resolve(8, false, 8);
        assertTrue(pool.over());
        assertEquals(0, pool.winner());
    }

    @Test
    void computerFindsTheOpenPot() {
        PoolLogic pool = table(10);
        pool.resolve(9, false, 9);
        // Player 0 has stripes now, so the computer has solids: put the 1 back and pass it the turn.
        pool.ball(1).pocketed = false;
        pool.resolve(-1, false);
        assertEquals(1, pool.turn());
        Ball cue = pool.ball(0);
        cue.x = 100;
        cue.y = 50;
        Ball one = pool.ball(1);
        one.x = 150;
        one.y = 50;
        PoolLogic.Shot shot = pool.aiShot();
        // Along the table towards the 1, nearly straight.
        assertTrue(Math.abs(Math.cos(shot.angle())) > 0.8);
        assertTrue(shot.power() > 0);
    }
}
