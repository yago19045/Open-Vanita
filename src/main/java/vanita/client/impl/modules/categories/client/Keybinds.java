package vanita.client.impl.modules.categories.client;

import com.google.auto.service.AutoService;
import vanita.client.impl.gui.keybinds.KeybindScreen;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.theme.Shade;

import java.awt.Color;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Opens the Keybind Manager: a keyboard showing which modules sit on which key. */
@AutoService(Module.class)
public class Keybinds extends Module {
    public static Keybinds INSTANCE;

    public final ColorSetting background = color("Background", "Keyboard panel color", new Color(236, 237, 242, 235), true).shade(Shade.DEEP);
    public final ColorSetting key = color("Key", "Free key color", new Color(255, 255, 255, 255), true).shade(Shade.DEEP);
    public final ColorSetting bound = color("Bound", "Color of keys with modules on them", new Color(208, 216, 255, 255), true).shade(Shade.DARKER);
    public final ColorSetting text = color("Text", "Key and popup text color", new Color(32, 33, 38, 255), true).shade(Shade.PALE);
    public final ColorSetting accent = color("Accent", "Highlights, the Add button and the selected key", new Color(92, 110, 255, 255), true).shade(Shade.SHIFT);
    public final ColorSetting popup = color("Popup", "Key popup color", new Color(255, 255, 255, 250), true).shade(Shade.DEEP);
    public final ColorSetting remove = color("Remove", "Remove button color", new Color(235, 72, 72, 255), true).shade(Shade.COMPLEMENT);
    public final BooleanSetting darken = bool("Darken", "Darkens the game behind the keyboard", true);

    public Keybinds() {
        super("Keybinds", "Keyboard view of every module bind", Category.CLIENT);
        INSTANCE = this;
    }

    @Override
    public boolean restoresEnabled() {
        return false;
    }

    @Override
    public void onEnable() {
        if (GUI.INSTANCE.isEnabled()) GUI.INSTANCE.disable();
        MC.gui.setScreen(new KeybindScreen());
        disable();
    }
}
