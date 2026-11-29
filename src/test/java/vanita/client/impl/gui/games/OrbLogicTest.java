package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.OrbLogic.Dir;
import vanita.client.impl.gui.games.OrbLogic.Mover;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrbLogicTest {

    /** Drones parked out of the way in a far corner. */
    private static OrbLogic quiet(OrbLogic orb) {
        for (Mover d : orb.drones()) {
            d.x = d.fromX = OrbLogic.W - 2;
            d.y = d.fromY = OrbLogic.H - 2;
        }
        return orb;
    }

    @Test
    void everyMazeIsFullyConnected() {
        for (int seed = 0; seed < 30; seed++) {
            assertTrue(new OrbLogic(new Random(seed)).connected(), "seed " + seed);
        }
    }

    @Test
    void playerStopsAtAWall() {
        OrbLogic orb = quiet(new OrbLogic(new Random(1)));
        orb.steer(Dir.UP);
        for (int i = 0; i < 5; i++) orb.update(OrbLogic.PLAYER_STEP);
        assertEquals(1, orb.player().y);
        assertEquals(1, orb.player().x);
    }

    @Test
    void walkingOverOrbsScores() {
        OrbLogic orb = new OrbLogic(new Random(1));
        orb.openField();
        quiet(orb);
        int before = orb.orbsLeft();
        orb.steer(Dir.RIGHT);
        orb.update(OrbLogic.PLAYER_STEP);
        orb.update(OrbLogic.PLAYER_STEP);
        assertEquals(3, orb.player().x);
        assertEquals(before - 2, orb.orbsLeft());
        assertEquals(20, orb.score());
    }

    @Test
    void droneSeesDownAClearCorridor() {
        OrbLogic orb = new OrbLogic(new Random(1));
        orb.openField();
        Mover drone = orb.drones().get(0);
        drone.x = 6;
        drone.y = 1;
        assertEquals(Dir.LEFT, orb.sees(drone));
        drone.y = 5;
        drone.x = 6;
        assertNull(orb.sees(drone));
    }

    @Test
    void touchingADroneCostsALife() {
        OrbLogic orb = new OrbLogic(new Random(1));
        orb.openField();
        quiet(orb);
        Mover drone = orb.drones().get(0);
        drone.x = drone.fromX = 2;
        drone.y = drone.fromY = 1;
        orb.steer(Dir.RIGHT);
        orb.update(OrbLogic.PLAYER_STEP);
        assertEquals(OrbLogic.LIVES - 1, orb.lives());
        // Everyone goes home once the caught pause is over.
        assertTrue(orb.dying() > 0);
        orb.update(OrbLogic.DEATH_TIME);
        assertEquals(1, orb.player().x);
    }

    @Test
    void frozenDronesAreHarmless() {
        OrbLogic orb = new OrbLogic(new Random(1));
        orb.openField();
        quiet(orb);
        Mover drone = orb.drones().get(0);
        drone.x = drone.fromX = 3;
        drone.y = drone.fromY = 1;
        orb.steer(Dir.RIGHT);
        orb.freezeForTest();
        orb.update(OrbLogic.PLAYER_STEP);
        orb.update(OrbLogic.PLAYER_STEP);
        assertEquals(3, orb.player().x);
        assertEquals(OrbLogic.LIVES, orb.lives());
    }
}
