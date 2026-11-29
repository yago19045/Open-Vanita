package vanita.client.impl.util.world;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import vanita.client.impl.util.world.CityBreakPlan.Mode;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CityBreakPlanTest {

    private static final float OBSIDIAN = 50f;
    private static final BlockPos A = new BlockPos(1, 64, 0);
    private static final BlockPos B = new BlockPos(0, 64, 1);
    private static final BlockPos C = new BlockPos(-1, 64, 0);

    @Test
    void obsidianTakesTheTimeOfAnEfficiencyFivePick() {
        assertEquals(43, CityBreakPlan.ticks(Mode.Normal, OBSIDIAN));
        assertEquals(30, CityBreakPlan.ticks(Mode.Fast, OBSIDIAN));
        assertEquals(1, CityBreakPlan.ticks(Mode.Instant, OBSIDIAN));
    }

    @Test
    void stagesRiseToTheLastAndReachBlockerBeforeTheBreak() {
        int total = CityBreakPlan.ticks(Mode.Fast, OBSIDIAN);
        assertEquals(0, CityBreakPlan.stage(0, total));
        assertEquals(9, CityBreakPlan.stage(total - 1, total));
        int prev = 0;
        for (int elapsed = 0; elapsed < total; elapsed++) {
            int stage = CityBreakPlan.stage(elapsed, total);
            assertEquals(true, stage >= prev);
            prev = stage;
        }
    }

    @Test
    void instantShowsTheLastStageOnItsOnlyTick() {
        assertEquals(9, CityBreakPlan.stage(0, 1));
    }

    @Test
    void nextGoesRoundTheRingSkippingWhatCannotBreak() {
        List<BlockPos> ring = List.of(A, B, C);
        assertEquals(A, CityBreakPlan.next(ring, pos -> true, null));
        assertEquals(B, CityBreakPlan.next(ring, pos -> true, A));
        assertEquals(A, CityBreakPlan.next(ring, pos -> true, C));
        assertEquals(C, CityBreakPlan.next(ring, pos -> !pos.equals(B), A));
    }

    @Test
    void nextIsTheSameBlockWhenOnlyItStands() {
        assertEquals(A, CityBreakPlan.next(List.of(A, B), A::equals, A));
    }

    @Test
    void nextIsNothingWhenNoBlockStands() {
        assertNull(CityBreakPlan.next(List.of(A, B), pos -> false, A));
    }
}
