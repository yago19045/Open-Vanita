package vanita.client.impl.setting;

import com.google.gson.JsonElement;
import lombok.Getter;
import lombok.Setter;
import vanita.client.impl.modules.Module;
import vanita.client.impl.util.log.Log;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public abstract class Setting<T> {

    @Getter private final String name;
    @Getter private final String description;
    @Setter private BooleanSupplier visibility;
    @Getter @Setter private Module module;
    @Getter private ParentSetting parent;

    protected T value;
    @Getter
    protected final T defaultValue;

    private final List<Consumer<T>> listeners = new CopyOnWriteArrayList<>();

    protected Setting(String name, String description, BooleanSupplier visibility, T defaultValue) {
        this.name = name;
        this.description = description;
        this.visibility = visibility;
        this.value = defaultValue;
        this.defaultValue = defaultValue;
    }

    public T get() { return value; }

    public final void set(T value) {
        T sanitized = sanitize(value);
        T old = this.value;
        this.value = sanitized;
        if (!Objects.equals(old, sanitized)) fireChanged();
    }

    protected T sanitize(T value) { return value; }

    public void reset() { set(defaultValue); }

    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S onChange(Consumer<T> listener) {
        listeners.add(Objects.requireNonNull(listener, "listener"));
        return (S) this;
    }

    protected void fireChanged() {
        T current = get();
        for (Consumer<T> listener : listeners) {
            try {
                listener.accept(current);
            } catch (Throwable t) {
                Log.error("Setting listener failed for " + name, t);
            }
        }
    }

    /** Own visibility, and every parent up the chain expanded and visible. */
    public boolean isVisible() {
        boolean own = visibility == null || visibility.getAsBoolean();
        return own && (parent == null || (parent.isExpanded() && parent.isVisible()));
    }

    /** Places this setting under {@code parent}; it only shows while the parent is expanded. Chain it last. */
    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S in(ParentSetting parent) {
        Objects.requireNonNull(parent, "parent");
        if (parent == this) throw new IllegalArgumentException("A setting cannot be its own parent: " + name);
        this.parent = parent;
        parent.onChildAdded();
        return (S) this;
    }

    /** Config key: the name, prefixed by the parents' paths ("Targets/Crystals/Range"). */
    public String getPath() {
        return parent == null ? name : parent.getPath() + "/" + name;
    }

    public abstract JsonElement toJson();

    public abstract void fromJson(JsonElement element);
}