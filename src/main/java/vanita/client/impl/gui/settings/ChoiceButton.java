package vanita.client.impl.gui.settings;

import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.setting.settings.ChoiceSetting;
import vanita.client.impl.theme.ClientThemeStore;
import vanita.client.impl.util.render.RenderUtil;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.awt.Color;
import java.util.List;

/** EnumButton for a ChoiceSetting: left click picks the next option, right click lists them all. */
public class ChoiceButton extends Button {

    private final ChoiceSetting setting;
    /** The list as it was laid out this frame, so a click picks what was drawn under it. */
    private List<String> shown = List.of();

    public ChoiceButton(ChoiceSetting setting, ModuleButton btn) {
        super(setting, btn);
        this.setting = setting;
    }

    private int dropHeight() {
        return Math.max(1, shown.size()) * (lineHeight() + 1) + 2;
    }

    private static String label(String option) {
        return option.isEmpty() ? "None" : option;
    }

    @Override
    public void render(GuiGraphicsExtractor context, int mx, int my, float delta, int alpha) {
        shown = setting.getOptions();
        String current = setting.current();
        Color theme = GUI.INSTANCE.theme.get();
        int col = new Color(theme.getRed(), theme.getGreen(), theme.getBlue(), (int) (theme.getAlpha() * (alpha / 255f))).getRGB();
        if (!ClientThemeStore.active().painter().choiceRow(context, getX(), getY(), getX() + getWidth(), getY() + getHeight(), alpha)) {
            RenderUtil.rect(context, getX(), getY(), getX() + getWidth(), getY() + getHeight(), col);
        }
        renderHover(context, mx, my, alpha);

        drawString(context, setting.getName(), textLeft(), getY(), new Color(255, 255, 255, alpha).getRGB(), alpha);
        String value = label(current);
        // A long file name gives way to the setting's name.
        int room = getWidth() - 6 - width(setting.getName());
        while (value.length() > 1 && width(value) > room) value = value.substring(0, value.length() - 2) + "…";
        drawString(context, "§7" + value, textRight() - width(value), getY(), new Color(128, 128, 128, alpha).getRGB(), alpha);
        float drop = openAnim.to(isOpen() ? 1f : 0f, 25f);

        if (drop > 0.001f) {
            int dropFull = dropHeight();
            int top = (int) (getY() + getHeight());
            context.enableScissor((int) getX(), top, (int) (getX() + getWidth()), top + (int) Math.ceil(dropFull * drop));
            int yOff = getHeight();
            if (shown.isEmpty()) {
                String text = "§7No files";
                drawString(context, text, getX() + getWidth() / 2f - width(text) / 2f, getY() + yOff, new Color(255, 255, 255, alpha).getRGB(), alpha);
            }
            for (String option : shown) {
                boolean selected = option.equals(current);
                boolean rowHover = mx >= getX() && mx <= getX() + getWidth() && my >= getY() + yOff && my < getY() + yOff + lineHeight();
                if (selected) RenderUtil.rect(context, getX() + 2, getY() + yOff, getX() + getWidth() - 2, getY() + yOff + lineHeight(), col);
                if (rowHover)
                    RenderUtil.rect(context, getX() + 2, getY() + yOff, getX() + getWidth() - 2, getY() + yOff + lineHeight(),
                            new Color(255, 255, 255, (int) (30 * (alpha / 255f))).getRGB());

                String text = (selected ? "§a" : "§7") + option;
                drawString(context, text, getX() + getWidth() / 2f - width(text) / 2f, getY() + yOff, new Color(255, 255, 255, alpha).getRGB(), alpha);
                yOff += lineHeight() + 1;
            }
            RenderUtil.rect(context, getX(), getY() + getHeight(), getX() + 1, getY() + getHeight() + dropFull - 1, col);
            RenderUtil.rect(context, getX() + getWidth() - 1, getY() + getHeight(), getX() + getWidth(), getY() + getHeight() + dropFull - 1, col);
            RenderUtil.rect(context, getX(), getY() + getHeight() + dropFull - 1, getX() + getWidth(), getY() + getHeight() + dropFull, col);

            context.disableScissor();
        }
    }

    @Override
    public void mouseClicked(int mx, int my, int btn) {
        if (isHovering(mx, my)) {
            if (btn == InputConstants.MOUSE_BUTTON_LEFT) setting.setNext();
            if (btn == InputConstants.MOUSE_BUTTON_RIGHT) setOpen(!isOpen());
            return;
        }
        if (!isOpen() || mx < getX() || mx > getX() + getWidth()) return;
        int yOff = getHeight();
        for (String option : shown) {
            if (my >= getY() + yOff && my < getY() + yOff + lineHeight()) {
                setting.set(option);
                return;
            }
            yOff += lineHeight() + 1;
        }
    }

    @Override
    public int getTotal() {
        return getHeight() + (int) Math.ceil(dropHeight() * openAnim.get());
    }
}
