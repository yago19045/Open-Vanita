package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.StarlineLogic.Enemy;
import vanita.client.impl.gui.games.StarlineLogic.Kind;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StarlineLogicTest {

    private static final float DT = 0.01f;

    @Test
    void shotKillsADrifterAndScores() {
        StarlineLogic game = new StarlineLogic(new Random(1));
        game.only(Kind.DRIFTER, game.shipX(), 60);
        for (int i = 0; i < 80 && !game.enemies().isEmpty(); i++) game.update(DT, 0, 0, true);
        assertTrue(game.score() >= Kind.DRIFTER.points);
    }

    @Test
    void tankTakesThreeHits() {
        StarlineLogic game = new StarlineLogic(new Random(1));
        Enemy tank = game.only(Kind.TANK, 80, 60);
        game.shoot(80, 70, 0, -230, false);
        game.update(DT, 0, 0, false);
        game.update(DT, 0, 0, false);
        game.update(DT, 0, 0, false);
        game.update(DT, 0, 0, false);
        game.update(DT, 0, 0, false);
        assertEquals(2, tank.hp);
        assertTrue(game.enemies().contains(tank));
    }

    @Test
    void hostileShotCostsALifeThenShieldsBriefly() {
        StarlineLogic game = new StarlineLogic(new Random(1));
        game.only(Kind.DRIFTER, 10, 10);
        game.shoot(game.shipX(), game.shipY() - 2, 0, 10, true);
        game.update(DT, 0, 0, false);
        assertEquals(StarlineLogic.LIVES - 1, game.lives());
        assertTrue(game.safe());
        game.shoot(game.shipX(), game.shipY() - 2, 0, 10, true);
        game.update(DT, 0, 0, false);
        assertEquals(StarlineLogic.LIVES - 1, game.lives());
    }

    @Test
    void hitWithOtherShotsAroundDoesNotCrash() {
        StarlineLogic game = new StarlineLogic(new Random(1));
        game.only(Kind.DRIFTER, 10, 10);
        game.shoot(game.shipX(), game.shipY() - 2, 0, 10, true);
        game.shoot(20, 30, 0, 10, true);
        game.shoot(40, 30, 0, -10, false);
        game.update(DT, 0, 0, false);
        assertEquals(StarlineLogic.LIVES - 1, game.lives());
        assertTrue(game.shots().stream().noneMatch(s -> s.hostile));
    }

    @Test
    void clearingAWaveBringsTheNext() {
        StarlineLogic game = new StarlineLogic(new Random(1));
        Enemy e = game.only(Kind.DRIFTER, 80, 60);
        game.shoot(80, 64, 0, -230, false);
        game.update(DT, 0, 0, false);
        assertFalse(game.enemies().contains(e));
        assertEquals(2, game.wave());
    }

    @Test
    void shipStaysInItsZone() {
        StarlineLogic game = new StarlineLogic(new Random(1));
        game.only(Kind.DRIFTER, 10, -100);
        for (int i = 0; i < 300; i++) game.update(DT, -1, -1, false);
        assertEquals(StarlineLogic.SHIP_R, game.shipX());
        assertEquals(StarlineLogic.SHIP_TOP, game.shipY());
    }
}
