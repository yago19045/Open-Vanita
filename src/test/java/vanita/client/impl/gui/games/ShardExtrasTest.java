package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.ShardLogic.Hunter;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShardExtrasTest {

    private static final float DT = 0.01f;

    @Test
    void aDashThrowsTheShipForwardThenRecharges() {
        ShardLogic game = new ShardLogic(new Random(1));
        game.only(2, 200, 130);
        game.place(30, 75, 0);
        assertTrue(game.dash());
        game.update(DT, 0, false, false);
        assertTrue(game.dashing());
        assertTrue(game.vx() > ShardLogic.MAX_SPEED);
        assertFalse(game.dash());
        for (float t = 0; t < ShardLogic.DASH_COOLDOWN; t += DT) game.update(DT, 0, false, false);
        assertFalse(game.dashing());
        assertEquals(1, game.dashCharge(), 1e-4);
        assertTrue(game.dash());
    }

    @Test
    void dashingThroughACrystalSmashesItUnhurt() {
        ShardLogic game = new ShardLogic(new Random(1));
        game.place(50, 75, 0);
        game.only(1, 50 + ShardLogic.SIZES[1] + ShardLogic.SHIP_R - 1, 75);
        game.crystals().add(new ShardLogic.Crystal(200, 20, 0, 0, 2));
        game.dash();
        game.update(DT, 0, false, false);
        assertTrue(game.happened(ShardLogic.SPLIT));
        assertFalse(game.happened(ShardLogic.HURT));
        assertEquals(100, game.shield(), 1e-3);
        assertEquals(1, game.broken().size());
    }

    @Test
    void huntersOnlyComeFromTheirWave() {
        ShardLogic game = new ShardLogic(new Random(1));
        game.skipTo(ShardLogic.HUNTER_WAVE - 1);
        assertTrue(game.hunters().isEmpty());
        game.skipTo(ShardLogic.HUNTER_WAVE);
        assertEquals(1, game.hunters().size());
    }

    @Test
    void aHunterSteersTowardTheShip() {
        ShardLogic game = new ShardLogic(new Random(1));
        game.only(2, 200, 130);
        game.place(40, 75, 0);
        Hunter hunter = game.hunt(180, 75);
        float start = Math.abs(hunter.x - game.x());
        for (int i = 0; i < 100; i++) game.update(DT, 0, false, false);
        assertTrue(Math.abs(hunter.x - game.x()) < start - 10);
    }

    @Test
    void aHunterTakesThreeBolts() {
        ShardLogic game = new ShardLogic(new Random(1));
        game.only(2, 200, 130);
        game.place(30, 40, 0);
        Hunter hunter = game.hunt(80, 40);
        boolean hit = false;
        boolean down = false;
        for (int i = 0; i < 300 && !down; i++) {
            // Pinned in place, so only the bolts matter.
            hunter.x = 80;
            hunter.y = 40;
            game.place(30, 40, 0);
            game.update(DT, 0, false, true);
            hit |= game.happened(ShardLogic.HUNTER_HIT);
            down = game.happened(ShardLogic.HUNTER_DOWN);
        }
        assertTrue(hit);
        assertTrue(down);
        assertTrue(game.hunters().isEmpty());
        assertEquals(1, game.downed().size());
        assertTrue(game.score() >= ShardLogic.HUNTER_POINTS);
    }

    @Test
    void aHunterRammingTheShipDrainsTheShield() {
        ShardLogic game = new ShardLogic(new Random(1));
        game.only(2, 200, 130);
        game.place(50, 75, 0);
        game.hunt(50 + ShardLogic.HUNTER_R + ShardLogic.SHIP_R - 1, 75);
        game.update(DT, 0, false, false);
        assertTrue(game.happened(ShardLogic.HURT));
        assertTrue(game.shield() <= 100 - ShardLogic.HUNTER_DAMAGE + 1);
    }

    @Test
    void theWaveWaitsForTheHunters() {
        ShardLogic game = new ShardLogic(new Random(1));
        game.place(50, 75, 0);
        game.only(0, 60, 75);
        game.hunt(200, 130);
        for (int i = 0; i < 20; i++) game.update(DT, 0, false, true);
        assertTrue(game.crystals().isEmpty());
        assertEquals(1, game.wave());
    }
}
