package vanita.client.impl.setting.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import vanita.client.impl.setting.ParentSetting;
import vanita.client.impl.setting.Setting;

import java.util.function.BooleanSupplier;

public class BooleanSetting extends Setting<Boolean> implements ParentSetting {

    /** GUI-only: never saved, so the JSON stays the plain value. */
    private boolean expanded;
    private boolean hasChildren;

    public BooleanSetting(String name, String description, BooleanSupplier visibility, boolean defaultValue) {
        super(name, description, visibility, defaultValue);
    }

    public BooleanSetting(String name, String description, boolean defaultValue) {
        super(name, description, null, defaultValue);
    }

    public void setValue(boolean value) {
        set(value);
    }

    @Override
    public boolean isExpanded() {
        return expanded;
    }

    @Override
    public void setExpanded(boolean expanded) {
        this.expanded = expanded;
    }

    @Override
    public boolean hasChildren() {
        return hasChildren;
    }

    @Override
    public void onChildAdded() {
        hasChildren = true;
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(get());
    }

    @Override
    public void fromJson(JsonElement element) {
        if (element != null && element.isJsonPrimitive()) {
            set(element.getAsBoolean());
        }
    }
}
