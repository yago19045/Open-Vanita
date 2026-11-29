package vanita.client.impl.event.events;

import vanita.client.impl.event.Event;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public record Render2DEvent(GuiGraphicsExtractor context, float delta) implements Event {

}