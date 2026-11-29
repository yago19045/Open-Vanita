package vanita.client.impl.gui.settings;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.gui.sound.SoundPickerScreen;
import vanita.client.impl.setting.settings.SoundSetting;

import java.awt.Color;

/** A sound: shows the picked one; left click opens the picker, right click clears it. */
public class SoundButton extends Button {

    private final SoundSetting setting;

    public SoundButton(SoundSetting setting, ModuleButton btn) {
        super(setting, btn);
        this.setting = setting;
    }

    @Override
    public void render(GuiGraphicsExtractor ctx, int mx, int my, float t, int alpha) {
        renderHover(ctx, mx, my, alpha);
        drawString(ctx, setting.getName(), textLeft(), getY(), new Color(255, 255, 255, alpha).getRGB(), alpha);
        String value = shown(getWidth() - 8 - width(setting.getName()));
        drawString(ctx, "§7" + value, textRight() - width(value), getY(), new Color(255, 255, 255, alpha).getRGB(), alpha);
    }

    /** The sound's name, cut from the left to fit {@code room}. */
    private String shown(int room) {
        String id = setting.get();
        if (id.isEmpty()) return "None";
        String name = id.substring(id.lastIndexOf('/') + 1);
        if (setting.getSound() == null) name = name + "?";
        while (name.length() > 1 && width(name) > room) name = name.substring(1);
        return name;
    }

    @Override
    public void mouseClicked(int mx, int my, int btn) {
        if (!isHovering(mx, my)) return;
        if (btn == InputConstants.MOUSE_BUTTON_LEFT) mc.gui.setScreen(new SoundPickerScreen(setting, mc.gui.screen()));
        else if (btn == InputConstants.MOUSE_BUTTON_RIGHT) setting.set("");
    }

    @Override
    public int getTotal() {
        return getHeight();
    }
}
