package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.OrbLogic.Dir;
import vanita.client.impl.gui.games.OrbLogic.Mover;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrbExtrasTest {

    /** An open field with the drones parked in a far corner. */
    private static OrbLogic field() {
        OrbLogic orb = new OrbLogic(new Random(1));
        orb.openField();
        for (Mover d : orb.drones()) {
            d.x = d.fromX = OrbLogic.W - 2;
            d.y = d.fromY = OrbLogic.H - 2;
        }
        return orb;
    }

    /** Down to just over half the orbs, then one more eaten. */
    private static OrbLogic halfway() {
        OrbLogic orb = field();
        orb.takeOrbs(orb.orbsLeft() / 2);
        orb.steer(Dir.RIGHT);
        orb.update(OrbLogic.PLAYER_STEP);
        return orb;
    }

    @Test
    void theFruitShowsUpHalfwayThroughALevel() {
        OrbLogic orb = field();
        assertEquals(-1, orb.fruitX());
        orb = halfway();
        assertTrue(orb.happened(OrbLogic.FRUIT_SHOWS));
        assertTrue(orb.fruitX() >= 0);
        assertFalse(orb.wall(orb.fruitX(), orb.fruitY()));
    }

    @Test
    void eatingTheFruitScores() {
        OrbLogic orb = halfway();
        Mover player = orb.player();
        player.x = player.fromX = orb.fruitX() - 1;
        player.y = player.fromY = orb.fruitY();
        int before = orb.score();
        orb.steer(Dir.RIGHT);
        orb.update(OrbLogic.PLAYER_STEP);
        assertTrue(orb.happened(OrbLogic.FRUIT));
        assertTrue(orb.score() >= before + OrbLogic.FRUIT_POINTS);
        assertEquals(-1, orb.fruitX());
    }

    @Test
    void theFruitGoesAfterAWhile() {
        OrbLogic orb = halfway();
        orb.steer(Dir.UP);
        boolean gone = false;
        for (float t = 0; t < OrbLogic.FRUIT_TIME + 1 && !gone; t += 0.1f) {
            orb.freezeForTest();
            orb.update(0.1f);
            gone = orb.happened(OrbLogic.FRUIT_GONE);
        }
        assertTrue(gone);
        assertEquals(-1, orb.fruitX());
    }

    @Test
    void aClearedLevelPausesBeforeTheNextMaze() {
        OrbLogic orb = field();
        orb.takeOrbs(orb.orbsLeft() - 1);
        // The last orb is wherever takeOrbs left it, near the start; walk the player onto it.
        Mover player = orb.player();
        int lastX = -1;
        int lastY = -1;
        for (int y = 0; y < OrbLogic.H; y++) {
            for (int x = 0; x < OrbLogic.W; x++) {
                if (orb.orb(x, y)) {
                    lastX = x;
                    lastY = y;
                }
            }
        }
        player.x = player.fromX = lastX - 1;
        player.y = player.fromY = lastY;
        orb.steer(Dir.RIGHT);
        orb.update(OrbLogic.PLAYER_STEP);
        assertTrue(orb.happened(OrbLogic.LEVEL));
        assertEquals(2, orb.level());
        assertTrue(orb.transition() > 0);
        assertEquals(0, orb.orbsLeft());
        orb.update(OrbLogic.LEVEL_PAUSE);
        assertEquals(0, orb.transition());
        assertTrue(orb.orbsLeft() > 0);
    }

    @Test
    void theOrbCountMatchesTheOrbsOnTheBoard() {
        for (int seed = 0; seed < 20; seed++) {
            OrbLogic orb = new OrbLogic(new Random(seed));
            int count = 0;
            for (int y = 0; y < OrbLogic.H; y++) {
                for (int x = 0; x < OrbLogic.W; x++) if (orb.orb(x, y)) count++;
            }
            assertEquals(count, orb.orbsLeft(), "seed " + seed);
        }
    }

    @Test
    void theLastLifeEndsTheGameOnlyAfterThePause() {
        OrbLogic orb = field();
        for (int life = 0; life < OrbLogic.LIVES; life++) {
            Mover drone = orb.drones().get(0);
            drone.x = drone.fromX = 2;
            drone.y = drone.fromY = 1;
            orb.steer(Dir.RIGHT);
            orb.update(OrbLogic.PLAYER_STEP);
            assertTrue(orb.happened(OrbLogic.CAUGHT));
            assertFalse(orb.over());
            orb.update(OrbLogic.DEATH_TIME);
        }
        assertTrue(orb.over());
    }
}
