package vanita.client.impl.modules.categories.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PistonCrystalMathTest {

    private static final BlockPos END = new BlockPos(10, 64, -5);

    @Test
    void crystalGoesBesideTheEndOnItsBase() {
        assertEquals(new BlockPos(11, 64, -5), PistonCrystalMath.crystalSpot(END, Direction.EAST));
        assertEquals(new BlockPos(11, 63, -5), PistonCrystalMath.base(END, Direction.EAST));
        assertEquals(new BlockPos(10, 63, -6), PistonCrystalMath.base(END, Direction.NORTH));
    }

    @Test
    void pistonSpotsSkipTheCrystalAndStayBehindIt() {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            List<BlockPos> spots = PistonCrystalMath.pistonSpots(END, side);
            assertEquals(16, spots.size());
            assertEquals(16, new HashSet<>(spots).size());
            BlockPos crystal = PistonCrystalMath.crystalSpot(END, side);
            assertFalse(spots.contains(crystal));
            assertFalse(spots.contains(crystal.above()));
            assertFalse(spots.contains(END));
            for (BlockPos spot : spots) {
                int back = (spot.getX() - END.getX()) * side.getStepX() + (spot.getZ() - END.getZ()) * side.getStepZ();
                assertTrue(back >= 1 && back <= 3, spot + " is " + back + " behind");
                int dy = spot.getY() - END.getY();
                assertTrue(dy == 0 || dy == 1);
            }
        }
    }

    @Test
    void firstPistonSpotPushesStraightFromTwoBack() {
        assertEquals(new BlockPos(12, 64, -5), PistonCrystalMath.pistonSpots(END, Direction.EAST).get(0));
    }

    @Test
    void powerNeverGoesInFront() {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            List<Direction> sides = PistonCrystalMath.powerSides(facing);
            assertEquals(5, sides.size());
            assertFalse(sides.contains(facing));
            assertEquals(facing.getOpposite(), sides.get(0));
        }
    }

    @Test
    void straightYawLooksTowardsTheSide() {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            assertEquals(side, PistonCrystalMath.looking(PistonCrystalMath.yaw(side), 5f, PistonCrystalMath.MARGIN));
        }
    }

    @Test
    void lookingFollowsPitchAndMargin() {
        assertEquals(Direction.DOWN, PistonCrystalMath.looking(0f, 80f, 5f));
        assertEquals(Direction.UP, PistonCrystalMath.looking(0f, -80f, 5f));
        assertEquals(Direction.SOUTH, PistonCrystalMath.looking(30f, 10f, 5f));
        assertEquals(Direction.WEST, PistonCrystalMath.looking(60f, 10f, 5f));
        // Right on the south/west boundary, and on the horizontal/down one.
        assertNull(PistonCrystalMath.looking(45f, 0f, 5f));
        assertNull(PistonCrystalMath.looking(0f, 45f, 5f));
    }

    @Test
    void pistonAimKeepsAGoodAim() {
        assertArrayEquals(new float[]{-80f, 20f}, PistonCrystalMath.pistonAim(-80f, 20f, Direction.EAST));
    }

    @Test
    void pistonAimTurnsTowardsTheSide() {
        float[] aim = PistonCrystalMath.pistonAim(-10f, 70f, Direction.EAST);
        assertEquals(-90f, aim[0], 1e-4);
        assertEquals(PistonCrystalMath.MAX_PITCH, aim[1], 1e-4);
        assertEquals(Direction.EAST, PistonCrystalMath.looking(aim[0], aim[1], PistonCrystalMath.MARGIN));
    }

    @Test
    void pistonAimStaysNearTheUnboundedYaw() {
        // 710 is 350 a lap on: north (180) is reached at 540, not by turning back past zero.
        float[] aim = PistonCrystalMath.pistonAim(710f, 0f, Direction.NORTH);
        assertEquals(540f, aim[0], 1e-4);
        assertEquals(Direction.NORTH, PistonCrystalMath.looking(aim[0], aim[1], PistonCrystalMath.MARGIN));
    }
}
