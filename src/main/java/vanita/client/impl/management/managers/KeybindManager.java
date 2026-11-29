package vanita.client.impl.management.managers;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.screens.TitleScreen;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.KeyInputEvent;
import vanita.client.impl.event.events.MouseInputEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.Sounds;
import vanita.client.impl.util.keyboard.BindAction;
import vanita.client.impl.util.keyboard.Keybinding;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

public class KeybindManager {

    public void initialize() {
        Events.on(KeyInputEvent.class, event -> {
            if (event.action() == InputConstants.REPEAT) return;
            handle(Keybinding.ofKey(event.key()).code(), event.action() == InputConstants.PRESS);
        });
        Events.on(MouseInputEvent.class, event ->
                handle(Keybinding.ofMouse(event.button()).code(), event.action() == InputConstants.PRESS));
    }

    private void handle(int code, boolean pressed) {
        boolean screenOpen = MC.gui.screen() != null;
        for (Module module : Manager.MODULE.getModules()) {
            // The GUI's bind also works on the title screen, so the ClickGUI opens from the main menu.
            boolean blocked = screenOpen && !(module == GUI.INSTANCE && MC.gui.screen() instanceof TitleScreen);
            BindAction action = BindAction.decide(module.bind.getKey(), module.bindMode.get(),
                    module.isEnabled(), code, pressed, blocked);
            boolean was = module.isEnabled();
            switch (action) {
                case TOGGLE -> module.toggle();
                case ENABLE -> module.enable();
                case DISABLE -> module.disable();
                case NONE -> {
                }
            }
            // The GUI module plays GuiOpen and GuiClose instead.
            if (module.isEnabled() != was && !screenOpen && module != GUI.INSTANCE) Sounds.trigger(Sounds.Event.BIND);
        }
    }
}
