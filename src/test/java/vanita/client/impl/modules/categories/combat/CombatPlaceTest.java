package vanita.client.impl.modules.categories.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CombatPlaceTest {
    private static final AABB PLAYER = new AABB(-0.3, 0, -0.3, 0.3, 1.8, 0.3);
    /** Flat ground at y = 0. */
    private static final Predicate<AABB> FLOOR = box -> box.minY >= -1.0E-7;

    @Test
    void walkingOnTheGroundMovesTheBoxEachTick() {
        List<AABB> path = CombatPlace.predict(FLOOR, PLAYER, 0.2, 0, 0, true, 3, true);
        assertEquals(3, path.size());
        for (int i = 0; i < 3; i++) {
            assertEquals(0.2 * (i + 1), path.get(i).getCenter().x, 1e-9);
            assertEquals(0, path.get(i).minY, 1e-9);
        }
    }

    @Test
    void fallingFollowsVanillaGravity() {
        AABB air = PLAYER.move(0, 10, 0);
        List<AABB> path = CombatPlace.predict(FLOOR, air, 0, 0, 0, false, 2, true);
        double first = -CombatPlace.GRAVITY * CombatPlace.DRAG;
        double second = (first - CombatPlace.GRAVITY) * CombatPlace.DRAG;
        assertEquals(10 + first, path.get(0).minY, 1e-9);
        assertEquals(10 + first + second, path.get(1).minY, 1e-9);
    }

    @Test
    void withoutRealYTheHeightStays() {
        AABB air = PLAYER.move(0, 10, 0);
        List<AABB> path = CombatPlace.predict(FLOOR, air, 0.1, -0.5, 0, false, 4, false);
        assertEquals(10, path.get(3).minY, 1e-9);
        assertEquals(0.4, path.get(3).getCenter().x, 1e-9);
    }

    @Test
    void aWallStopsTheBox() {
        Predicate<AABB> wall = box -> FLOOR.test(box) && box.maxX <= 1.0 + 1.0E-7;
        List<AABB> path = CombatPlace.predict(wall, PLAYER, 0.3, 0, 0, true, 5, true);
        assertEquals(0.6, path.get(4).getCenter().x, 1e-9);
    }

    @Test
    void theFeetAreTheBlockUnderTheCentre() {
        assertEquals(new BlockPos(2, 64, -1), CombatPlace.feet(PLAYER.move(2.5, 64, -0.5)));
    }
}
