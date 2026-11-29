package vanita.client.impl.event.events;

import net.minecraft.world.item.ItemStack;
import vanita.client.impl.event.Event;

/** The local player just finished using {@code stack} (ate, drank, ...), a copy taken before it was used up. */
public record FinishUsingEvent(ItemStack stack) implements Event {}
