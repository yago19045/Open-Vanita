package vanita.client.impl.util.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PearlPathTest {
    private static final Vec3 START = new Vec3(0.5, 100.5, 0.5);
    private static final Vec3 EAST = new Vec3(1.5, 0, 0);

    private static List<BlockPos> flight(Vec3 velocity, int skip, int ticks) {
        return PearlPath.blocks(START, velocity, skip, ticks, block -> false, block -> false);
    }

    @Test
    void followsTheThrowInOrderWithoutGaps() {
        List<BlockPos> path = flight(EAST, 0, 4);
        assertEquals(new BlockPos(0, 100, 0), path.getFirst());
        for (int i = 1; i < path.size(); i++) {
            assertTrue(path.get(i).distManhattan(path.get(i - 1)) <= 2, path.get(i - 1) + " to " + path.get(i));
            assertTrue(path.get(i).getX() >= path.get(i - 1).getX());
        }
        // 1.5 blocks a tick for 4 ticks, a little less with the drag.
        assertEquals(6, path.getLast().getX());
    }

    @Test
    void fallsWithGravity() {
        BlockPos end = flight(EAST, 0, 30).getLast();
        assertTrue(end.getY() < 90, "ended at " + end);
    }

    @Test
    void skippedTicksGiveNoBlocks() {
        List<BlockPos> path = flight(EAST, 2, 4);
        assertFalse(path.contains(new BlockPos(1, 100, 0)));
        assertEquals(flight(EAST, 0, 4).getLast(), path.getLast());
    }

    @Test
    void stopsAtTheFirstSolidBlockLeavingItOut() {
        BlockPos wall = new BlockPos(5, 100, 0);
        List<BlockPos> path = PearlPath.blocks(START, EAST, 0, 30, wall::equals, block -> false);
        assertEquals(new BlockPos(4, 100, 0), path.getLast());
    }

    @Test
    void aSolidBlockInTheSkippedTicksStillStopsThePearl() {
        BlockPos wall = new BlockPos(1, 100, 0);
        assertTrue(PearlPath.blocks(START, EAST, 2, 30, wall::equals, block -> false).isEmpty());
    }

    @Test
    void waterSlowsThePearl() {
        List<BlockPos> wet = PearlPath.blocks(START, EAST, 0, 10, block -> false, block -> true);
        assertTrue(wet.getLast().getX() < flight(EAST, 0, 10).getLast().getX());
    }
}
