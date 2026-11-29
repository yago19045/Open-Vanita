package vanita.client.impl.modules.categories.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaceModuleTest {

    @Test
    void aCrystalJustHitStopsBlockingAndIsHitAgainLater() {
        assertTrue(PlaceModule.hitFresh(1000L, 1000L));
        assertTrue(PlaceModule.hitFresh(1000L, 1099L));
        assertFalse(PlaceModule.hitFresh(1000L, 1100L));
        assertFalse(PlaceModule.hitFresh(null, 1000L));
    }

    @Test
    void aSpotIsNotClickedTwiceForTheSameHit() {
        assertTrue(PlaceModule.clickDue(null, 0L, 1000L));
        assertFalse(PlaceModule.clickDue(1000L, 1000L, 1050L));
        assertTrue(PlaceModule.clickDue(1000L, 1000L, 1100L));
    }

    @Test
    void aNewHitClearsTheSpotAtOnce() {
        assertTrue(PlaceModule.clickDue(1000L, 1050L, 1050L));
    }

    @Test
    void aCrystalBlocksItsOwnCellAndTheHalvesOfItsNeighbours() {
        // Fight log: the enemy crystal on 10,0,12 kept Surround's blocks at 10,1,12 and 9,1,11 from going in.
        net.minecraft.world.phys.AABB box = PlaceModule.crystalBox(new net.minecraft.world.phys.Vec3(10.5, 1.0, 12.5));
        assertTrue(box.intersects(new net.minecraft.world.phys.AABB(new net.minecraft.core.BlockPos(10, 1, 12))));
        assertTrue(box.intersects(new net.minecraft.world.phys.AABB(new net.minecraft.core.BlockPos(9, 1, 11))));
        // Two cells away, or under its base: free.
        assertFalse(box.intersects(new net.minecraft.world.phys.AABB(new net.minecraft.core.BlockPos(8, 1, 12))));
        assertFalse(box.intersects(new net.minecraft.world.phys.AABB(new net.minecraft.core.BlockPos(10, 0, 12))));
    }
}
