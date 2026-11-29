package vanita.client.impl.event.events;

import net.minecraft.world.level.chunk.LevelChunk;
import vanita.client.impl.event.Event;

/** A chunk the server just sent, on the client thread, with its block entities in place. */
public record ChunkLoadEvent(LevelChunk chunk) implements Event {
}
