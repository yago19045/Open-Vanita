package vanita.client.impl.util.world;

import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.function.Predicate;

/** How .citybreak paces itself and picks its next block. Pure numbers. */
public final class CityBreakPlan {

    /** Progress per tick times hardness for an Efficiency V netherite pickaxe with no effects: (9 + 26) / 30. */
    private static final float BEST_TOOL = 35f / 30f;
    /** Break stages run 0 to 9. */
    private static final int LAST_STAGE = 9;
    private static final int STAGES = 10;
    /** Absorbs float rounding, so 0.7 of a whole number of ticks does not round up a tick. */
    private static final float ROUNDING = 1e-3f;

    /** Speed: Normal mines the whole break, Fast Speedmine's 0.7, Instant shows the last stage for a single tick. */
    public enum Mode {
        Instant(0f), Fast(0.7f), Normal(1f);

        private final float share;

        Mode(float share) {
            this.share = share;
        }
    }

    private CityBreakPlan() {}

    /** Ticks a block of this hardness takes to break; at least one, so a warning always goes out first. */
    public static int ticks(Mode mode, float hardness) {
        return Math.max(1, (int) Math.ceil(mode.share * hardness / BEST_TOOL - ROUNDING));
    }

    /** The break stage to show {@code elapsed} ticks into a break of {@code total} ticks. */
    public static int stage(int elapsed, int total) {
        return Math.min(LAST_STAGE, (elapsed + 1) * STAGES / total);
    }

    /** The first block of {@code ring} that can go after {@code last}, wrapping around, so every side takes its turn. */
    public static BlockPos next(List<BlockPos> ring, Predicate<BlockPos> breakable, BlockPos last) {
        int start = last == null ? 0 : ring.indexOf(last) + 1;
        for (int i = 0; i < ring.size(); i++) {
            BlockPos pos = ring.get((start + i) % ring.size());
            if (breakable.test(pos)) return pos;
        }
        return null;
    }
}
