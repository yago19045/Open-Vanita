package vanita.client.impl.event.events;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.world.inventory.Slot;
import vanita.client.impl.event.CancellableEvent;

import java.util.List;

public final class AbstractContainerScreenRenderTooltipEvent extends CancellableEvent {
    public static int mouseX;
    public static int mouseY;

    private final Screen screen;
    private final Slot slot;
    private List<ClientTooltipComponent> tooltipComponents;
    private int x;
    private int y;

    public AbstractContainerScreenRenderTooltipEvent(Screen screen, Slot slot, List<ClientTooltipComponent> tooltipComponents,
                                                     int x, int y, int currentMouseX, int currentMouseY) {
        this.screen = screen;
        this.slot = slot;
        this.tooltipComponents = tooltipComponents;
        this.x = x;
        this.y = y;
        mouseX = currentMouseX;
        mouseY = currentMouseY;
    }

    public Screen getScreen() {
        return screen;
    }

    public Slot getSlot() {
        return slot;
    }

    public List<ClientTooltipComponent> getTooltipComponents() {
        return tooltipComponents;
    }

    public void setTooltipComponents(List<ClientTooltipComponent> tooltipComponents) {
        this.tooltipComponents = tooltipComponents;
    }

    public int getX() {
        return x;
    }

    public void setX(int x) {
        this.x = x;
    }

    public int getY() {
        return y;
    }

    public void setY(int y) {
        this.y = y;
    }
}
