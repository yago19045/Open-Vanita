package vanita.client.impl.modules.categories.player;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/** ExtraBreak's second block and the record of the blocks Speedmine broke last. */
final class SpeedmineExtraBreak {
    private SpeedmineExtraBreak() {}

    /** The second block: it got START and STOP when it was picked; the server finishes it once its progress is full. */
    static final class Target {
        private final BlockPos pos;
        private float progress;

        Target(BlockPos pos) {
            this.pos = pos;
        }

        BlockPos pos() {
            return pos;
        }

        void addProgress(float amount) {
            progress += amount;
        }

        float clampedProgress() {
            return Mth.clamp(progress, 0f, 1f);
        }
    }

    /** The blocks a break went out for in the last 200 ms, and the last such block that was not air. */
    static final class Tracker {
        private static final long KEEP_MS = 200L;

        private final Map<BlockPos, Long> breaks = new HashMap<>();
        private final LongSupplier clock;
        private Block lastBlock;

        Tracker() {
            this(System::currentTimeMillis);
        }

        Tracker(LongSupplier clock) {
            this.clock = clock;
        }

        synchronized void prune() {
            long now = clock.getAsLong();
            breaks.values().removeIf(at -> now - at >= KEEP_MS);
        }

        /** {@code block}: the block there now, null for air. */
        synchronized void track(BlockPos pos, Block block) {
            breaks.put(pos, clock.getAsLong());
            if (block != null) lastBlock = block;
        }

        synchronized boolean tracked(BlockPos pos) {
            return breaks.containsKey(pos);
        }

        Block lastBlock() {
            return lastBlock;
        }
    }
}
