package vanita.client.impl.setting.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.util.log.Log;

import java.util.function.BooleanSupplier;

public class EnumSetting<E extends Enum<E>> extends Setting<E> {

    private final Class<E> enumClass;
    /** Old saved values that now mean one of the constants (a setting that was a toggle before). */
    private final java.util.Map<String, E> aliases = new java.util.HashMap<>();

    public EnumSetting(String name, String description, BooleanSupplier visibility, E defaultValue) {
        super(name, description, visibility, defaultValue);
        this.enumClass = defaultValue.getDeclaringClass();
    }

    public EnumSetting(String name, String description, E defaultValue) {
        this(name, description, null, defaultValue);
    }

    /** Reads {@code legacy} from an old config as {@code value}. */
    public EnumSetting<E> alias(String legacy, E value) {
        aliases.put(legacy, value);
        return this;
    }

    public E[] getValues() {
        return enumClass.getEnumConstants();
    }

    public void setNext() {
        E[] values = getValues();
        set(values[(get().ordinal() + 1) % values.length]);
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(get().name());
    }

    @Override
    public void fromJson(JsonElement element) {
        if (element == null || !element.isJsonPrimitive()) return;
        String str = element.getAsString();
        E alias = aliases.get(str);
        if (alias != null) {
            set(alias);
            return;
        }
        for (java.util.Map.Entry<String, E> entry : aliases.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(str)) {
                set(entry.getValue());
                return;
            }
        }
        try {
            set(Enum.valueOf(enumClass, str));
            return;
        } catch (IllegalArgumentException ignored) {
        }
        for (E val : getValues()) {
            if (val.name().equalsIgnoreCase(str)) {
                set(val);
                return;
            }
        }
        Log.warn("Unknown enum value '{}' for setting {}", str, getName());
        reset();
    }
}