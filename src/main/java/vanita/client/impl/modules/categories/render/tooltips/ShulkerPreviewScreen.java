package vanita.client.impl.modules.categories.render.tooltips;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ShulkerBoxMenu;

public class ShulkerPreviewScreen extends ShulkerBoxScreen {
    private static boolean renderingPreview;
    private final Screen parentScreen;

    public ShulkerPreviewScreen(ShulkerBoxMenu menu, Inventory inventory, Component title, Screen parentScreen) {
        super(menu, inventory, title);
        this.parentScreen = parentScreen;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        renderingPreview = true;
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        renderingPreview = false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (keyCode == 256) { // GLFW.GLFW_KEY_ESCAPE
            if (minecraft != null) {
                minecraft.gui.setScreen(this.parentScreen);
            }
            return true;
        }
        return super.keyPressed(event);
    }

    public static boolean isRenderingPreview() {
        return renderingPreview;
    }
}
