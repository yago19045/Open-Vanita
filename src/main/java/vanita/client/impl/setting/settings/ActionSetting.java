package vanita.client.impl.setting.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import vanita.client.impl.setting.Setting;

import java.util.function.BooleanSupplier;

/** A button in the ClickGUI that runs an action when clicked; it holds no value and saves nothing. */
public class ActionSetting extends Setting<Boolean> {
    private final Runnable action;

    public ActionSetting(String name, String description, BooleanSupplier visibility, Runnable action) {
        super(name, description, visibility, false);
        this.action = action;
    }

    public void run() {
        action.run();
    }

    @Override
    public JsonElement toJson() {
        return JsonNull.INSTANCE;
    }

    @Override
    public void fromJson(JsonElement element) {
    }
}
