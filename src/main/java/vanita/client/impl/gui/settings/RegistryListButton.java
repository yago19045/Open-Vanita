package vanita.client.impl.gui.settings;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.gui.registry.RegistryPickerScreen;
import vanita.client.impl.setting.settings.RegistryListSetting;

import java.awt.Color;

/** A block or item list: shows how many are picked, and opens the picker on click. */
public class RegistryListButton extends Button {

    private final RegistryListSetting setting;

    public RegistryListButton(RegistryListSetting setting, ModuleButton btn) {
        super(setting, btn);
        this.setting = setting;
    }

    @Override
    public void render(GuiGraphicsExtractor ctx, int mx, int my, float t, int alpha) {
        renderHover(ctx, mx, my, alpha);
        String count = "[" + setting.size() + "]";
        drawLabel(ctx, setting.getName(), textLeft(), getY(), textRight() - width(count) - 4 - textLeft(),
                new Color(255, 255, 255, alpha).getRGB(), alpha, isHovering(mx, my));
        drawString(ctx, "\u00a77" + count, textRight() - width(count), getY(), new Color(255, 255, 255, alpha).getRGB(), alpha);
    }

    @Override
    public void mouseClicked(int mx, int my, int btn) {
        if (isHovering(mx, my) && btn == InputConstants.MOUSE_BUTTON_LEFT) mc.gui.setScreen(new RegistryPickerScreen(setting, mc.gui.screen()));
    }

    @Override
    public int getTotal() {
        return getHeight();
    }
}
