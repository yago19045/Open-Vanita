package vanita.client.impl.setting.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import vanita.client.impl.setting.ParentSetting;
import vanita.client.impl.setting.Setting;

/** A collapsible header with no value of its own; what it saves is whether it is expanded. */
public class GroupSetting extends Setting<Boolean> implements ParentSetting {

    public GroupSetting(String name, String description) {
        super(name, description, null, false);
    }

    @Override
    public boolean isExpanded() {
        return get();
    }

    @Override
    public void setExpanded(boolean expanded) {
        set(expanded);
    }

    @Override
    public boolean hasChildren() {
        return true;
    }

    @Override
    public void onChildAdded() {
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
