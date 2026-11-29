package vanita.client.impl.util.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TntCageTest {
    private static final BlockPos FOOT = new BlockPos(10, 64, 10);

    @Test
    void oneBlockTargetGetsFloorSidesAndRoof() {
        List<BlockPos> cage = TntCage.cage(Set.of(FOOT));
        // Floor, four sides three high, roof.
        assertEquals(1 + 4 * 3 + 1, cage.size());
        assertEquals(FOOT.below(), cage.get(0));
        assertEquals(FOOT.above(3), cage.get(cage.size() - 1));
        assertTrue(cage.contains(FOOT.east().above(2)));
        assertTrue(cage.contains(FOOT.north()));
    }

    @Test
    void theTntSpotAndTheTargetStayFree() {
        List<BlockPos> cage = TntCage.cage(Set.of(FOOT));
        assertFalse(cage.contains(TntCage.tnt(FOOT)));
        assertFalse(cage.contains(FOOT));
        assertFalse(cage.contains(FOOT.above()));
        assertEquals(FOOT.above(2), TntCage.tnt(FOOT));
    }

    @Test
    void withoutTheRoofTheCageStopsAtTheTntLevel() {
        List<BlockPos> cage = TntCage.cage(Set.of(FOOT), false);
        assertEquals(1 + 4 * 3, cage.size());
        assertFalse(cage.contains(FOOT.above(3)));
        assertTrue(cage.contains(FOOT.west().above(2)));
    }

    @Test
    void twoBlockTargetIsCagedAsOne() {
        BlockPos other = FOOT.east();
        List<BlockPos> cage = TntCage.cage(Set.of(FOOT, other));
        assertFalse(cage.contains(other));
        assertTrue(cage.contains(other.below()));
        assertTrue(cage.contains(other.above(3)));
        assertTrue(cage.contains(other.east().above(2)));
    }

    @Test
    void openingFacesThePlayerHorizontally() {
        BlockPos tnt = TntCage.tnt(FOOT);
        assertEquals(Direction.EAST, TntCage.opening(new Vec3(14, 66, 10), tnt));
        assertEquals(Direction.WEST, TntCage.opening(new Vec3(6, 66, 10), tnt));
        assertEquals(Direction.SOUTH, TntCage.opening(new Vec3(10, 66, 14), tnt));
        assertEquals(Direction.NORTH, TntCage.opening(new Vec3(10, 66, 6), tnt));
    }
}
