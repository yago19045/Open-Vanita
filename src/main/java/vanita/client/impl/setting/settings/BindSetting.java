package vanita.client.impl.setting.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.ChatFormatting;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.keyboard.Keybinding;

import java.util.function.BooleanSupplier;

public class BindSetting extends Setting<Keybinding> {

    public BindSetting(String name, String description, BooleanSupplier visibility, int defaultKey) {
        super(name, description, visibility, Keybinding.ofCode(defaultKey));
    }

    public BindSetting(String name, String description, boolean visibility, int defaultKey) {
        this(name, description, () -> visibility, defaultKey);
    }

    public BindSetting(String name, String description, int defaultKey) {
        this(name, description, (BooleanSupplier) null, defaultKey);
    }

    public void setValue(Keybinding keybinding) {
        set(keybinding);
    }

    /** A bind the player set (GUI, keybind screen): says so in chat. */
    public void bindByUser(Keybinding keybinding) {
        set(keybinding);
        String who = getModule() == null ? getPath()
                : getName().equals("Bind") && getParent() == null ? getModule().getName()
                : getModule().getName() + " " + getPath();
        ChatUtil.sendInfo("bind:" + who, keybinding.isNone() ? who + " unbound"
                : who + " bound to " + ChatFormatting.AQUA + keybinding.displayName());
    }

    public int getKey() {
        return get().code();
    }

    public void setKey(int key) {
        set(Keybinding.ofCode(key));
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(getKey());
    }

    @Override
    public void fromJson(JsonElement element) {
        if (element != null && element.isJsonPrimitive()) {
            try {
                setKey(element.getAsInt());
            } catch (Exception ignored) {
            }
        }
    }
}
