package vanita.client.impl.gui.settings;

import vanita.client.impl.gui.GUIScreen;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.setting.settings.BindSetting;
import vanita.client.impl.util.animation.Anim;
import vanita.client.impl.util.keyboard.BindMode;
import vanita.client.impl.util.keyboard.KeyCodes;
import vanita.client.impl.util.keyboard.Keybinding;
import vanita.client.impl.util.render.RenderUtil;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.mojang.blaze3d.platform.InputConstants;

import java.awt.Color;

/**
 * A bind row. Left click captures the next key or mouse button; on a module's own bind, right click opens a list of
 * the bind modes (Toggle, Hold, Reverse) under the row, like an enum's.
 */
public class BindButton extends Button {

    private static final BindMode[] MODES = BindMode.values();

    private final BindSetting setting;
    private final Anim modesAnim = new Anim(0f);
    private boolean modesOpen;

    public BindButton(BindSetting setting, ModuleButton btn) {
        super(setting, btn);
        this.setting = setting;
    }

    /** The module whose own bind this is, or null for any other bind setting. */
    private Module owner() {
        Module module = setting.getModule();
        return module != null && module.bind == setting ? module : null;
    }

    private int dropHeight() {
        return MODES.length * (lineHeight() + 1) + 2;
    }

    @Override
    public void render(GuiGraphicsExtractor ctx, int mx, int my, float delta, int alpha) {
        super.render(ctx, mx, my, delta, alpha);
        if (getButton() != null && !getButton().isOpen()) modesOpen = false;
        float o = openAnim.to(isOpen() ? 1f : 0f, 25f);
        if (o > 0.001f) {
            Color theme = GUI.INSTANCE.theme.get();
            RenderUtil.rect(ctx, getX(), getY(), getX() + getWidth(), getY() + getHeight(),
                    new Color(theme.getRed(), theme.getGreen(), theme.getBlue(),
                            (int) (theme.getAlpha() * 0.6f * o * (alpha / 255f))).getRGB());
        }
        renderHover(ctx, mx, my, alpha);

        Module owner = owner();
        if (isOpen()) {
            drawString(ctx, "§7Press button" + GUIScreen.getInstance().getSym(), textLeft(), getY(), new Color(255, 255, 255, alpha).getRGB(), alpha);
        } else {
            String val = setting.get().displayName();
            if (owner != null && owner.bindMode.get() != BindMode.Toggle) val += " §8" + owner.bindMode.get().name();
            drawString(ctx, "Button", textLeft(), getY(), new Color(255, 255, 255, alpha).getRGB(), alpha);
            drawString(ctx, "§7" + val, textRight() - width(val), getY(), new Color(255, 255, 255, alpha).getRGB(), alpha);
        }
        if (owner != null) renderModes(ctx, mx, my, alpha, owner);
    }

    private void renderModes(GuiGraphicsExtractor ctx, int mx, int my, int alpha, Module owner) {
        float drop = modesAnim.to(modesOpen ? 1f : 0f, 25f);
        if (drop <= 0.001f) return;
        Color theme = GUI.INSTANCE.theme.get();
        int col = new Color(theme.getRed(), theme.getGreen(), theme.getBlue(), (int) (theme.getAlpha() * (alpha / 255f))).getRGB();
        int dropFull = dropHeight();
        int top = (int) (getY() + getHeight());
        ctx.enableScissor((int) getX(), top, (int) (getX() + getWidth()), top + (int) Math.ceil(dropFull * drop));
        int yOff = getHeight();
        for (BindMode mode : MODES) {
            boolean selected = owner.bindMode.get() == mode;
            boolean rowHover = mx >= getX() && mx <= getX() + getWidth() && my >= getY() + yOff && my < getY() + yOff + lineHeight();
            if (selected) RenderUtil.rect(ctx, getX() + 2, getY() + yOff, getX() + getWidth() - 2, getY() + yOff + lineHeight(), col);
            if (rowHover) RenderUtil.rect(ctx, getX() + 2, getY() + yOff, getX() + getWidth() - 2, getY() + yOff + lineHeight(),
                    new Color(255, 255, 255, (int) (30 * (alpha / 255f))).getRGB());

            String text = (selected ? "§a" : "§7") + mode.name();
            int c = selected ? 128 : 255;
            drawString(ctx, text, getX() + getWidth() / 2f - width(text) / 2f, getY() + yOff, new Color(c, c, c, alpha).getRGB(), alpha);
            yOff += lineHeight() + 1;
        }
        RenderUtil.rect(ctx, getX(), getY() + getHeight(), getX() + 1, getY() + getHeight() + dropFull - 1, col);
        RenderUtil.rect(ctx, getX() + getWidth() - 1, getY() + getHeight(), getX() + getWidth(), getY() + getHeight() + dropFull - 1, col);
        RenderUtil.rect(ctx, getX(), getY() + getHeight() + dropFull - 1, getX() + getWidth(), getY() + getHeight() + dropFull, col);

        ctx.disableScissor();
    }

    @Override
    public void mouseClicked(int mx, int my, int btn) {
        if (isOpen()) {
            // LMB/RMB reach every visible setting, so they only cancel the capture
            int glfwButton = KeyCodes.mouseToGlfw(btn);
            if (glfwButton >= 2) setting.bindByUser(Keybinding.ofMouse(glfwButton));
            setOpen(false);
            return;
        }
        Module owner = owner();
        if (isHovering(mx, my)) {
            if (btn == InputConstants.MOUSE_BUTTON_LEFT) setOpen(true);
            else if (btn == InputConstants.MOUSE_BUTTON_RIGHT && owner != null) modesOpen = !modesOpen;
            return;
        }
        if (modesOpen && owner != null && btn == InputConstants.MOUSE_BUTTON_LEFT && isHoveringModes(mx, my)) {
            int row = (int) ((my - getY() - getHeight()) / (lineHeight() + 1));
            if (row >= 0 && row < MODES.length) owner.setBindMode(MODES[row]);
        }
    }

    private boolean isHoveringModes(double mx, double my) {
        int h = (lineHeight() + 1) * MODES.length;
        return mx >= getX() && mx <= getX() + getWidth() && my >= getY() + getHeight() && my < getY() + getHeight() + h;
    }

    @Override
    public void onKeyPressed(int key) {
        if (isOpen()) {
            boolean clear = key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_DELETE;
            setting.bindByUser(clear ? Keybinding.none() : Keybinding.ofKey(KeyCodes.toGlfw(key)));
            setOpen(false);
        }
    }

    @Override
    public int getTotal() {
        return getHeight() + (int) Math.ceil(dropHeight() * modesAnim.get());
    }
}
