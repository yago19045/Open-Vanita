package vanita.client.impl.gui.settings;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.setting.settings.ActionSetting;

import java.awt.Color;

/** An {@link ActionSetting}: its name with an arrow, and a left click runs it. */
public class ActionButton extends Button {

    private final ActionSetting setting;

    public ActionButton(ActionSetting setting, ModuleButton btn) {
        super(setting, btn);
        this.setting = setting;
    }

    @Override
    public void render(GuiGraphicsExtractor ctx, int mx, int my, float t, int alpha) {
        renderHover(ctx, mx, my, alpha);
        int white = new Color(255, 255, 255, alpha).getRGB();
        String marker = ">";
        drawLabel(ctx, setting.getName(), textLeft(), getY(), textRight() - width(marker) - 4 - textLeft(), white, alpha, isHovering(mx, my));
        drawString(ctx, "§7" + marker, textRight() - width(marker), getY(), white, alpha);
    }

    @Override
    public void mouseClicked(int mx, int my, int btn) {
        if (isHovering(mx, my) && btn == InputConstants.MOUSE_BUTTON_LEFT) setting.run();
    }

    @Override
    public int getTotal() {
        return getHeight();
    }
}
