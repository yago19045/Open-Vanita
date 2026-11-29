package vanita.client.impl.modules.categories.client;

import com.google.auto.service.AutoService;
import lombok.Getter;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.ColorSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.awt.Color;

@AutoService(Module.class)
public class Notification extends Module {
    @Getter
    private static Notification instance;
    public ColorSetting prefixColor;

    public Notification() {
        super("Notification", "Module toggle notifications", Category.CLIENT);
        instance = this;

        Color defaultColor = (GUI.INSTANCE != null) ? GUI.INSTANCE.theme.get() : new Color(163, 135, 255, 255);

        prefixColor = color("Prefix Color", "Color of chat prefix", defaultColor, true);
    }

    public void notify(String moduleName, boolean enabled, int hashId) {
        if (!this.isEnabled()) return;

        MutableComponent msg = ChatUtil.prefix()
                .append(Component.literal(moduleName + " was ")
                        .withStyle(Style.EMPTY.withColor(0xFFFFFF)))
                .append(Component.literal(enabled ? "enabled" : "disabled")
                        .withStyle(Style.EMPTY.withColor(enabled ? 0x55FF55 : 0xFF5555)));

        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui != null) {
            // One line per module that changes as it is toggled, instead of a new line every time.
            mc.execute(() -> ChatUtil.sendReplacing("toggle:" + moduleName, msg));
        }
    }
}