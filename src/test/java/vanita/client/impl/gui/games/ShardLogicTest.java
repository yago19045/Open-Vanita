package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShardLogicTest {

    private static final float DT = 0.01f;

    @Test
    void shotSplitsABigCrystalInTwo() {
        ShardLogic game = new ShardLogic(new Random(1));
        game.place(50, 75, 0);
        game.only(2, 90, 75);
        for (int i = 0; i < 40 && game.crystals().size() == 1; i++) game.update(DT, 0, false, true);
        assertEquals(2, game.crystals().size());
        assertTrue(game.crystals().stream().allMatch(c -> c.size == 1));
    }

    @Test
    void smallestCrystalLeavesAShardThatRaisesTheMultiplier() {
        ShardLogic game = new ShardLogic(new Random(1));
        game.place(50, 75, 0);
        game.only(0, 70, 75);
        // A second crystal far off keeps the wave from ending.
        game.crystals().add(new ShardLogic.Crystal(200, 20, 0, 0, 2));
        for (int i = 0; i < 40 && game.shards().isEmpty(); i++) game.update(DT, 0, false, true);
        assertEquals(1, game.shards().size());
        ShardLogic.Shard shard = game.shards().get(0);
        game.place(shard.x, shard.y, 0);
        game.update(DT, 0, false, false);
        assertEquals(2, game.multiplier());
    }

    @Test
    void crystalHitDrainsTheShieldOnce() {
        ShardLogic game = new ShardLogic(new Random(1));
        game.place(50, 75, 0);
        game.only(2, 50 + ShardLogic.SIZES[2] + ShardLogic.SHIP_R - 1, 75);
        game.update(DT, 0, false, false);
        float after = game.shield();
        assertTrue(after < 100 - 30);
        assertTrue(game.hurt());
    }

    @Test
    void shipBouncesOffTheWall() {
        ShardLogic game = new ShardLogic(new Random(1));
        game.only(2, 200, 130);
        game.place(ShardLogic.SHIP_R + 1, 75, (float) Math.PI);
        for (int i = 0; i < 30; i++) game.update(DT, 0, true, false);
        assertTrue(game.x() >= ShardLogic.SHIP_R);
        assertTrue(game.vx() >= 0);
    }

    @Test
    void clearingTheArenaStartsABiggerWave() {
        ShardLogic game = new ShardLogic(new Random(1));
        game.place(50, 75, 0);
        game.only(0, 60, 75);
        for (int i = 0; i < 20 && game.wave() == 1; i++) game.update(DT, 0, false, true);
        assertEquals(2, game.wave());
        assertEquals(4, game.crystals().size());
    }
}
