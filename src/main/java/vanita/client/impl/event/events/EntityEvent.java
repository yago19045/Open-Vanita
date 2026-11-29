package vanita.client.impl.event.events;

import net.minecraft.world.entity.Entity;
import vanita.client.impl.event.Event;

/** Entity events, posted on the client thread. Listen to the record, not to EntityEvent. */
public interface EntityEvent extends Event {

    /** The server's AddEntity packet just put {@code entity} in the client level. */
    record Spawn(Entity entity) implements EntityEvent {}
}
