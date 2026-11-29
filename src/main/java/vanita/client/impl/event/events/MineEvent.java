package vanita.client.impl.event.events;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import vanita.client.impl.event.Event;

/** Speedmine's block events, posted on the client thread. Listen to the record, not to MineEvent. */
public interface MineEvent extends Event {

    /**
     * The break for {@code pos} just went out (right after STOP_DESTROY_BLOCK). {@code delayed} is the secondary: the
     * server finishes it in its own tick, not when the packet arrives. {@code state}: the block that was broken, null
     * when unknown.
     */
    record Broken(BlockPos pos, boolean delayed, BlockState state) implements MineEvent {
        public Broken(BlockPos pos, boolean delayed) {
            this(pos, delayed, null);
        }
    }

    /**
     * GrimSpeedmine's STOP_DESTROY_BLOCK for {@code pos} just went out, after its swap back. GrimV3 only: the other
     * Speedmine posts {@link Broken}.
     */
    record Stopped(BlockPos pos) implements MineEvent {
    }
}
