package vanita.client.impl.event.events;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import vanita.client.impl.event.Event;

/** The local player broke the block at {@code pos} with vanilla mining; {@code state} is what stood there. */
public record BlockBreakEvent(BlockPos pos, BlockState state) implements Event {}
