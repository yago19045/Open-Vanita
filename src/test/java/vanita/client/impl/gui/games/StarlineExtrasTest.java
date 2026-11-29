package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.games.StarlineLogic.Enemy;
import vanita.client.impl.gui.games.StarlineLogic.Kind;
import vanita.client.impl.gui.games.StarlineLogic.Perk;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StarlineExtrasTest {

    private static final float DT = 0.01f;

    @Test
    void everyFifthWaveBringsABoss() {
        StarlineLogic game = new StarlineLogic(new Random(1));
        game.skipTo(4);
        for (int i = 0; i < 150; i++) game.update(DT, 0, 0, false);
        assertNull(game.boss());
        game.skipTo(StarlineLogic.BOSS_EVERY);
        assertEquals(StarlineLogic.BOSS_EVERY, game.wave());
        for (int i = 0; i < 150; i++) game.update(DT, 0, 0, false);
        assertNotNull(game.boss());
    }

    @Test
    void theBossStaysAtTheTopAndFires() {
        StarlineLogic game = new StarlineLogic(new Random(1));
        Enemy boss = game.only(Kind.BOSS, StarlineLogic.W / 2, -20);
        boss.fireIn = 0;
        boolean fired = false;
        for (int i = 0; i < 500; i++) {
            game.update(DT, 0, 0, false);
            fired |= game.shots().stream().anyMatch(s -> s.hostile);
        }
        assertTrue(fired);
        assertEquals(StarlineLogic.BOSS_Y, boss.y);
        assertTrue(game.enemies().contains(boss));
    }

    @Test
    void theBossTakesManyHitsAndPaysBig() {
        StarlineLogic game = new StarlineLogic(new Random(1));
        Enemy boss = game.only(Kind.BOSS, 80, StarlineLogic.BOSS_Y);
        int hits = boss.hp();
        for (int i = 0; i < hits - 1; i++) {
            game.shoot(boss.x, boss.y + 2, 0, -1, false);
            game.update(DT / 10, 0, 0, false);
        }
        assertTrue(game.enemies().contains(boss));
        game.shoot(boss.x, boss.y + 2, 0, -1, false);
        game.update(DT / 10, 0, 0, false);
        assertTrue(game.happened(StarlineLogic.BOSS_DOWN));
        assertTrue(game.score() >= Kind.BOSS.points);
    }

    @Test
    void aBombClearsTheFieldAndHostileFire() {
        StarlineLogic game = new StarlineLogic(new Random(1));
        game.only(Kind.TANK, 80, 60);
        game.shoot(40, 100, 0, 10, true);
        assertTrue(game.bomb());
        assertTrue(game.enemies().isEmpty());
        assertTrue(game.shots().stream().noneMatch(s -> s.hostile));
        assertEquals(Kind.TANK.points, game.score());
        assertEquals(1, game.killed().size());
        assertEquals(StarlineLogic.BOMBS - 1, game.bombs());
    }

    @Test
    void aBombOnlyHurtsTheBoss() {
        StarlineLogic game = new StarlineLogic(new Random(1));
        Enemy boss = game.only(Kind.BOSS, 80, StarlineLogic.BOSS_Y);
        game.bomb();
        assertTrue(game.enemies().contains(boss));
        assertEquals(Kind.BOSS.hp - StarlineLogic.BOMB_DAMAGE, boss.hp());
    }

    @Test
    void bombsRunOutAndComeBackWithTheNextLife() {
        StarlineLogic game = new StarlineLogic(new Random(1));
        game.only(Kind.DRIFTER, 10, -100);
        for (int i = 0; i < StarlineLogic.BOMBS; i++) assertTrue(game.bomb());
        assertFalse(game.bomb());
        game.shoot(game.shipX(), game.shipY() - 2, 0, 10, true);
        game.update(DT, 0, 0, false);
        assertEquals(StarlineLogic.LIVES - 1, game.lives());
        assertEquals(StarlineLogic.BOMBS, game.bombs());
    }

    @Test
    void aShieldSoaksUpOneHit() {
        StarlineLogic game = new StarlineLogic(new Random(1));
        game.only(Kind.DRIFTER, 10, -100);
        game.drop(Perk.SHIELD);
        game.update(DT, 0, 0, false);
        assertTrue(game.shield());
        game.shoot(game.shipX(), game.shipY() - 2, 0, 10, true);
        game.update(DT, 0, 0, false);
        assertTrue(game.happened(StarlineLogic.SHIELD_BREAK));
        assertFalse(game.shield());
        assertEquals(StarlineLogic.LIVES, game.lives());
    }
}
