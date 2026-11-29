package vanita.client.impl.modules.categories.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AntiFeetPlaceTest {
    /** A player standing in the middle of block 0,64,0. */
    private static final AABB IN_HOLE = new AABB(0.2, 64, 0.2, 0.8, 65.8, 0.8);

    @Test
    void theFeetPlaceIsTheFourBlocksAroundTheFeet() {
        assertTrue(AntiFeetPlace.beside(IN_HOLE, new BlockPos(1, 64, 0)));
        assertTrue(AntiFeetPlace.beside(IN_HOLE, new BlockPos(0, 64, -1)));
        assertFalse(AntiFeetPlace.beside(IN_HOLE, new BlockPos(0, 64, 0)));
        assertFalse(AntiFeetPlace.beside(IN_HOLE, new BlockPos(1, 65, 0)));
        assertFalse(AntiFeetPlace.beside(IN_HOLE, new BlockPos(1, 64, 1)));
    }

    @Test
    void theirBlockBreakingGetsGlassAtOnce() {
        assertEquals(1000L, AntiFeetPlace.glassFrom(false, 1000L, 80L));
    }

    @Test
    void ourGlassBreakingIsTheCrystalsTurnForThePingPlusAMargin() {
        assertEquals(1000L + 80L + AntiFeetPlace.CRYSTAL_MARGIN_MS, AntiFeetPlace.glassFrom(true, 1000L, 80L));
        assertEquals(1000L + AntiFeetPlace.CRYSTAL_MAX_MS, AntiFeetPlace.glassFrom(true, 1000L, 5000L));
    }

    @Test
    void theRocketGoesOnTheCentreOfTheTopOfTheBlockBelowTheSpot() {
        assertEquals(new Vec3(1.5, 64.0, 0.5), AntiFeetPlace.rocketHit(new BlockPos(1, 63, 0)));
    }

    @Test
    void aSpotIsRocketedAgainOnlyOnceTheLastRocketHadTimeToShow() {
        assertTrue(AntiFeetPlace.rocketDue(null, 1000L));
        assertFalse(AntiFeetPlace.rocketDue(1000L, 1000L + AntiFeetPlace.ROCKET_WAIT_MS - 1));
        assertTrue(AntiFeetPlace.rocketDue(1000L, 1000L + AntiFeetPlace.ROCKET_WAIT_MS));
    }
}
