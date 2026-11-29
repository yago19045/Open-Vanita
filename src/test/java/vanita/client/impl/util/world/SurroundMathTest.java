package vanita.client.impl.util.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurroundMathTest {

    /** A player's box (0.6 wide, 1.8 tall) standing at x, y, z. */
    private static AABB player(double x, double y, double z) {
        return new AABB(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3);
    }

    @Test
    void aJumpThatLandsBackKeepsTheHeight() {
        assertFalse(SurroundMath.heightChanged(64, 65.2, false));
        assertFalse(SurroundMath.heightChanged(64, 64, true));
        assertFalse(SurroundMath.heightChanged(64, 64.0625, true));
    }

    @Test
    void landingHigherOrDroppingBelowChangesTheHeight() {
        assertTrue(SurroundMath.heightChanged(64, 65, true));
        assertTrue(SurroundMath.heightChanged(64, 64.5, true));
        assertTrue(SurroundMath.heightChanged(64, 63.5, false));
        assertTrue(SurroundMath.heightChanged(64, 63, true));
    }

    @Test
    void centredPlayerStandsInOneBlock() {
        assertEquals(Set.of(new BlockPos(0, 64, 0)), SurroundMath.feet(player(0.5, 64, 0.5)));
        assertFalse(SurroundMath.straddles(player(0.5, 64, 0.5)));
    }

    @Test
    void straddlingPlayerStandsInFour() {
        Set<BlockPos> feet = SurroundMath.feet(player(1.0, 64, 1.0));
        assertEquals(Set.of(new BlockPos(0, 64, 0), new BlockPos(1, 64, 0), new BlockPos(0, 64, 1), new BlockPos(1, 64, 1)), feet);
        assertTrue(SurroundMath.straddles(player(1.0, 64, 1.0)));
    }

    @Test
    void flushAgainstABlockEdgeStaysInOne() {
        // The box's side lies exactly on x = 1.
        assertEquals(1, SurroundMath.feet(player(0.7, 64, 0.5)).size());
    }

    @Test
    void partialBlocksRoundUp() {
        // On an enchanting table (0.75 high) the feet are in the block above it; on a slab too.
        assertEquals(Set.of(new BlockPos(0, 65, 0)), SurroundMath.feet(player(0.5, 64.75, 0.5)));
        assertEquals(Set.of(new BlockPos(0, 65, 0)), SurroundMath.feet(player(0.5, 64.5, 0.5)));
        // Just off the ground after a small hop it is still the same block.
        assertEquals(Set.of(new BlockPos(0, 64, 0)), SurroundMath.feet(player(0.5, 64.3, 0.5)));
    }

    @Test
    void ringOfOneBlockIsFourSidesAndTheFloorFirst() {
        List<BlockPos> ring = SurroundMath.ring(Set.of(new BlockPos(0, 64, 0)), true);
        assertEquals(5, ring.size());
        assertEquals(new BlockPos(0, 63, 0), ring.get(0));
        assertTrue(ring.containsAll(List.of(new BlockPos(1, 64, 0), new BlockPos(-1, 64, 0), new BlockPos(0, 64, 1), new BlockPos(0, 64, -1))));
        assertEquals(4, SurroundMath.ring(Set.of(new BlockPos(0, 64, 0)), false).size());
    }

    @Test
    void ringOfFourBlocksIsEight() {
        Set<BlockPos> feet = SurroundMath.feet(player(1.0, 64, 1.0));
        List<BlockPos> ring = SurroundMath.ring(feet, false);
        assertEquals(8, ring.size());
        for (BlockPos pos : ring) assertFalse(feet.contains(pos));
        assertEquals(12, SurroundMath.ring(feet, true).size());
    }

    @Test
    void centringCloseByLandsOnTheMiddle() {
        Vec3 middle = new Vec3(0.5, 64, 0.5);
        assertEquals(middle, SurroundMath.centreStep(new Vec3(0.7, 64, 0.4), middle, 0.3));
    }

    @Test
    void centringFarAwayMovesAtMostOneStepTowardsTheMiddle() {
        Vec3 middle = new Vec3(0.5, 64, 0.5);
        Vec3 step = SurroundMath.centreStep(new Vec3(0.95, 64, 0.95), middle, 0.3);
        assertEquals(0.3, step.distanceTo(new Vec3(0.95, 64, 0.95)), 1e-9);
        assertEquals(step.x, step.z, 1e-9);
        assertTrue(step.x < 0.95 && step.x > 0.5);
        assertEquals(64, step.y);
    }

    @Test
    void smartFaceRaisesTheRingAndCoverGoesOverTheHead() {
        List<BlockPos> ring = List.of(new BlockPos(1, 64, 0), new BlockPos(-1, 64, 0));
        assertEquals(List.of(new BlockPos(1, 65, 0), new BlockPos(-1, 65, 0)), SurroundMath.raised(ring));
        assertEquals(List.of(new BlockPos(0, 66, 0)), SurroundMath.cover(List.of(new BlockPos(0, 64, 0)), 1.8));
        assertEquals(List.of(new BlockPos(0, 65, 0)), SurroundMath.cover(List.of(new BlockPos(0, 64, 0)), 0.6));
    }

    @Test
    void yawMatchesMinecraftsCompass() {
        Vec3 eye = new Vec3(0.5, 65.62, 0.5);
        // Minecraft: yaw 0 looks south (+z), 90 west (-x), 180 north, -90 east.
        assertEquals(0f, SurroundMath.yawTo(eye, new Vec3(0.5, 64.5, 1.5)), 1e-3);
        assertEquals(90f, SurroundMath.yawTo(eye, new Vec3(-0.5, 64.5, 0.5)), 1e-3);
        assertEquals(-90f, SurroundMath.yawTo(eye, new Vec3(1.5, 64.5, 0.5)), 1e-3);
        assertEquals(10f, SurroundMath.yawDifference(355f, 5f), 1e-3);
        assertEquals(180f, SurroundMath.yawDifference(0f, 180f), 1e-3);
    }

    @Test
    void theBlockYouLookAtGoesFirstAndLowerWinsATie() {
        Vec3 eye = new Vec3(0.5, 65.62, 0.5);
        BlockPos south = new BlockPos(0, 64, 1), north = new BlockPos(0, 64, -1), southBelow = new BlockPos(0, 63, 1);
        assertTrue(SurroundMath.yawCost(0f, eye, south) < SurroundMath.yawCost(0f, eye, north));
        assertTrue(SurroundMath.yawCost(0f, eye, southBelow) < SurroundMath.yawCost(0f, eye, south));
    }
}
