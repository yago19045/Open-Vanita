package vanita.client.impl.gui.hud;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.gui.Frame;
import vanita.client.impl.gui.GUIScreen;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.HUD;
import vanita.client.impl.util.render.RenderUtil;

import java.awt.Color;

/** The ClickGUI's page above the modules: the HUD category's column, and the HUD elements to drag about. */
public class HudEditorPage {

    private static HudEditorPage INSTANCE;

    private final Minecraft mc = Minecraft.getInstance();
    private final Frame frame;

    public Hud currentDragging;
    public boolean anyHover;
    private float dragX;
    private float dragY;
    private boolean dragging;

    public HudEditorPage() {
        int screenW = mc.getWindow().getGuiScaledWidth();
        int x = (screenW - (GUI.INSTANCE.columnWidth() + 4)) / 2;
        frame = new Frame(Module.Category.HUD, x, 50);
        INSTANCE = this;
    }

    public static HudEditorPage getInstance() {
        if (INSTANCE == null) INSTANCE = new HudEditorPage();
        return INSTANCE;
    }

    /** The HUD editor page is open: placeholders show so empty elements can still be dragged. */
    public static boolean editing() {
        return Minecraft.getInstance().gui.screen() instanceof GUIScreen gui && gui.onHudEditorPage();
    }

    private static int gui(double screen) {
        return (int) screen;
    }

    /** The element being dragged right now, or null. */
    public static Hud draggedNow() {
        return INSTANCE != null && INSTANCE.dragging ? INSTANCE.currentDragging : null;
    }

    /** Lets go of whatever was being dragged, as leaving the page does. */
    public void leave() {
        dragging = false;
        currentDragging = null;
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, int alpha) {
        anyHover = false;
        float fade = alpha / 255f;
        float centerX = context.guiWidth() / 2f;
        float centerY = context.guiHeight() / 2f;
        RenderUtil.rect(context, centerX - 0.5f, 0, centerX + 0.5f, context.guiHeight(), new Color(255, 255, 255, (int) (90 * fade)).getRGB());
        RenderUtil.rect(context, 0, centerY - 0.5f, context.guiWidth(), centerY + 0.5f, new Color(255, 255, 255, (int) (90 * fade)).getRGB());

        if (dragging && currentDragging != null) {
            updateModulePosition(mouseX, mouseY);
        }
        Hud.layout();

        for (Hud module : Hud.getHudModules()) {
            if (!module.isEnabled()) continue;
            Hud.renderModule(context, module);
        }

        if (frame.isVisible()) frame.render(context, gui(mouseX), gui(mouseY), delta, alpha);
    }

    public void mouseClicked(double mouseX, double mouseY, int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            for (Hud module : Hud.getHudModules()) {
                if (!module.isEnabled()) continue;
                if (!module.isHovering((int) mouseX, (int) mouseY)) continue;
                currentDragging = module;
                dragX = (float) mouseX - module.getX();
                // From its saved spot, not where the stacking moved it: it does not jump when picked up.
                dragY = (float) mouseY - (module.getY() - module.stackShift());
                dragging = true;
                return;
            }
            currentDragging = null;
        }
        if (frame.isVisible()) frame.mouseClicked(gui(mouseX), gui(mouseY), button);
    }

    public void mouseReleased(double mouseX, double mouseY, int button) {
        if (dragging && currentDragging != null) currentDragging.droppedLast();
        dragging = false;
        frame.mouseReleased(gui(mouseX), gui(mouseY), button);
    }

    public void mouseScrolled(double mouseX, double mouseY, double vertical) {
        if (frame.isVisible()) frame.mouseScrolled(mouseX, mouseY, vertical);
    }

    public void keyPressed(int keyCode) {
        if (!frame.isOpen()) return;
        if (keyCode == InputConstants.KEY_UP) frame.setY(frame.getY() - 10);
        if (keyCode == InputConstants.KEY_DOWN) frame.setY(frame.getY() + 10);
        if (keyCode == InputConstants.KEY_LEFT) frame.setX(frame.getX() - 10);
        if (keyCode == InputConstants.KEY_RIGHT) frame.setX(frame.getX() + 10);
        frame.onKeyPressed(keyCode);
    }

    public void keyReleased(int keyCode) {
        frame.keyReleased(keyCode);
    }

    public void charTyped(char c) {
        frame.charTyped(c, 0);
    }

    private void updateModulePosition(int mouseX, int mouseY) {
        Hud module = currentDragging;
        int offset = HUD.getInstance() != null ? HUD.getInstance().offset.getInt() : 2;
        float scaledWidth = mc.getWindow().getGuiScaledWidth();
        float scaledHeight = mc.getWindow().getGuiScaledHeight();
        float width = module.getWidth();
        float height = module.getHeight();

        float x = (mouseX - dragX - offset) / (scaledWidth - width - 2 * offset);
        float y = (mouseY - dragY - offset) / (scaledHeight - height - 2 * offset);

        x = Math.max(0.0f, Math.min(1.0f, x));
        y = Math.max(0.0f, Math.min(1.0f, y));

        float snapThreshold = 0.025f;
        x = applySnapping(x, snapThreshold);
        y = applySnapping(y, snapThreshold);

        module.setPosX(x);
        module.setPosY(y);
    }

    private float applySnapping(float value, float snapThreshold) {
        if (value < snapThreshold) return 0.0f;
        if (value > 1.0f - snapThreshold) return 1.0f;
        if (Math.abs(value - 0.5f) < snapThreshold) return 0.5f;
        return value;
    }
}
