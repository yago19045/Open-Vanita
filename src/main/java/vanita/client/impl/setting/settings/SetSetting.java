package vanita.client.impl.setting.settings;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import vanita.client.impl.setting.Setting;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;

public class SetSetting<T> extends Setting<Set<T>> {

    private final Class<T> type;

    public SetSetting(String name, String description, BooleanSupplier visibility, Class<T> type, Set<T> defaultValues) {
        super(name, description, visibility, Set.copyOf(defaultValues));
        this.type = type;
        this.value = new LinkedHashSet<>(defaultValues);
    }

    public SetSetting(String name, String description, Class<T> type, Set<T> defaultValues) {
        this(name, description, null, type, defaultValues);
    }

    public SetSetting(String name, String description, Class<T> type) {
        this(name, description, null, type, Set.of());
    }

    @Override
    public Set<T> get() {
        return Collections.unmodifiableSet(value);
    }

    @Override
    protected Set<T> sanitize(Set<T> newValues) {
        return new LinkedHashSet<>(newValues);
    }

    public Class<T> getType() {
        return type;
    }

    public Set<T> getDefaultValues() {
        return defaultValue;
    }

    public boolean add(T value) {
        boolean changed = this.value.add(value);
        if (changed) fireChanged();
        return changed;
    }

    public boolean remove(T value) {
        boolean changed = this.value.remove(value);
        if (changed) fireChanged();
        return changed;
    }

    public boolean contains(T value) { return this.value.contains(value); }
    public int size() { return value.size(); }
    public boolean isEmpty() { return value.isEmpty(); }

    public void clear() {
        if (value.isEmpty()) return;
        value.clear();
        fireChanged();
    }

    public void toggle(T value) {
        if (!this.value.remove(value)) this.value.add(value);
        fireChanged();
    }

    @Override
    public JsonElement toJson() {
        JsonArray array = new JsonArray();
        for (T v : value) {
            switch (v) {
                case String s -> array.add(new JsonPrimitive(s));
                case Number n -> array.add(new JsonPrimitive(n));
                case Boolean b -> array.add(new JsonPrimitive(b));
                case Enum<?> e -> array.add(new JsonPrimitive(e.name()));
                default -> array.add(new JsonPrimitive(v.toString()));
            }
        }
        return array;
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void fromJson(JsonElement element) {
        if (element == null || !element.isJsonArray()) return;
        Set<T> parsed = new LinkedHashSet<>();
        for (JsonElement e : element.getAsJsonArray()) {
            if (!e.isJsonPrimitive()) continue;
            try {
                if (type == String.class) parsed.add((T) e.getAsString());
                else if (type == Integer.class) parsed.add((T) Integer.valueOf(e.getAsInt()));
                else if (type == Double.class) parsed.add((T) Double.valueOf(e.getAsDouble()));
                else if (type == Float.class) parsed.add((T) Float.valueOf(e.getAsFloat()));
                else if (type == Long.class) parsed.add((T) Long.valueOf(e.getAsLong()));
                else if (type == Boolean.class) parsed.add((T) Boolean.valueOf(e.getAsBoolean()));
                else if (type.isEnum()) parsed.add((T) Enum.valueOf((Class) type, e.getAsString()));
            } catch (Exception ignored) {
            }
        }
        set(parsed);
    }
}