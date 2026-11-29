package vanita.client.impl.gui.settings;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.setting.settings.GroupSetting;

import java.awt.Color;

/** Header row of a {@link GroupSetting}: name, "+" or "-" on the right, any click toggles it open. */
public class GroupButton extends Button {

    private final GroupSetting setting;

    public GroupButton(GroupSetting setting, ModuleButton btn) {
        super(setting, btn);
        this.setting = setting;
    }

    @Override
    public void render(GuiGraphicsExtractor ctx, int mx, int my, float t, int alpha) {
        renderHover(ctx, mx, my, alpha);
        int white = new Color(255, 255, 255, alpha).getRGB();
        // Same marker BooleanButton draws for its children, so open and closed are told apart.
        String marker = setting.isExpanded() ? "-" : "+";
        drawLabel(ctx, setting.getName(), textLeft(), getY(), textRight() - width(marker) - 4 - textLeft(), white, alpha, isHovering(mx, my));
        drawString(ctx, marker, textRight() - width(marker), getY(), white, alpha);
    }

    @Override
    public void mouseClicked(int mx, int my, int btn) {
        if (isHovering(mx, my) && (btn == InputConstants.MOUSE_BUTTON_LEFT || btn == InputConstants.MOUSE_BUTTON_RIGHT)) {
            setting.setExpanded(!setting.isExpanded());
        }
    }

    @Override
    public int getTotal() {
        return getHeight();
    }
}
