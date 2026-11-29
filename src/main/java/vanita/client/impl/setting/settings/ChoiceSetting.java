package vanita.client.impl.setting.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import vanita.client.impl.setting.Setting;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** One of a list that is only known at runtime, like the files in a folder. Shown like an EnumSetting. */
public class ChoiceSetting extends Setting<String> {

    private final Supplier<List<String>> options;

    public ChoiceSetting(String name, String description, BooleanSupplier visibility, Supplier<List<String>> options) {
        super(name, description, visibility, "");
        this.options = options;
    }

    public List<String> getOptions() {
        return options.get();
    }

    /** The saved value when it is still an option, else the first option ("" when there is none). */
    public String current() {
        List<String> list = getOptions();
        if (list.contains(get())) return get();
        return list.isEmpty() ? "" : list.get(0);
    }

    public void setNext() {
        List<String> list = getOptions();
        if (list.isEmpty()) return;
        set(list.get((list.indexOf(current()) + 1) % list.size()));
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(get());
    }

    @Override
    public void fromJson(JsonElement element) {
        if (element != null && element.isJsonPrimitive()) set(element.getAsString());
    }
}
