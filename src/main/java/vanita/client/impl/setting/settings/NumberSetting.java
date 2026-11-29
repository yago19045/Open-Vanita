package vanita.client.impl.setting.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import lombok.Getter;
import vanita.client.impl.setting.Setting;

import java.util.function.BooleanSupplier;

public class NumberSetting extends Setting<Number> {

    @Getter private final Number min;
    @Getter private final Number max;
    @Getter private final Number step;
    private final String displayIfMin;
    private final String displayIfMax;
    /** Display only (e.g. "m"); never saved. */
    private String suffix = "";

    public NumberSetting(String name, String description, BooleanSupplier visibility,
                         Number min, Number max, Number defaultValue, Number step,
                         String displayIfMin, String displayIfMax) {
        super(name, description, visibility, fractional(defaultValue, min, max, step) ? (Number) defaultValue.doubleValue() : defaultValue);
        boolean promoted = fractional(defaultValue, min, max, step);
        this.min = promoted ? (Number) min.doubleValue() : min;
        this.max = promoted ? (Number) max.doubleValue() : max;
        this.step = step != null ? (promoted ? (Number) step.doubleValue() : step) : defaultStep(this.defaultValue);
        this.displayIfMin = displayIfMin;
        this.displayIfMax = displayIfMax;
    }

    public NumberSetting(String name, String description, BooleanSupplier visibility, Number min, Number max, Number defaultValue, Number step) {
        this(name, description, visibility, min, max, defaultValue, step, null, null);
    }

    public NumberSetting(String name, String description, BooleanSupplier visibility, Number min, Number max, Number defaultValue) {
        this(name, description, visibility, min, max, defaultValue, null, null, null);
    }

    public NumberSetting(String name, String description, BooleanSupplier visibility, Number min, Number max, Number defaultValue, String displayIfMin) {
        this(name, description, visibility, min, max, defaultValue, null, displayIfMin, null);
    }

    public NumberSetting(String name, String description, Number min, Number max, Number defaultValue, Number step, String displayIfMin, String displayIfMax) {
        this(name, description, null, min, max, defaultValue, step, displayIfMin, displayIfMax);
    }

    public NumberSetting(String name, String description, Number min, Number max, Number defaultValue, Number step) {
        this(name, description, null, min, max, defaultValue, step, null, null);
    }

    public NumberSetting(String name, String description, Number min, Number max, Number defaultValue) {
        this(name, description, null, min, max, defaultValue, null, null, null);
    }

    /**
     * An int default with a fractional min, max or step (num("Delay", 0.1, 1, 1, 0.05)) means a decimal setting:
     * left as an int it would clamp every value to a whole number.
     */
    static boolean fractional(Number defaultValue, Number min, Number max, Number step) {
        if (!(defaultValue instanceof Integer)) return false;
        return hasFraction(min) || hasFraction(max) || hasFraction(step);
    }

    private static boolean hasFraction(Number n) {
        return (n instanceof Double || n instanceof Float) && n.doubleValue() != Math.rint(n.doubleValue());
    }

    private static Number defaultStep(Number defaultValue) {
        return switch (defaultValue) {
            case Long ignored -> 1L;
            case Float ignored -> 0.1f;
            case Double ignored -> 0.1d;
            default -> 1;
        };
    }

    @Override
    protected Number sanitize(Number value) {
        return switch (defaultValue) {
            case Integer ignored -> Math.clamp(value.intValue(), min.intValue(), max.intValue());
            case Long ignored -> Math.clamp(value.longValue(), min.longValue(), max.longValue());
            case Float ignored -> Math.clamp(value.floatValue(), min.floatValue(), max.floatValue());
            case Double ignored -> Math.clamp(value.doubleValue(), min.doubleValue(), max.doubleValue());
            default -> value;
        };
    }

    public String getRenderText() {
        if (displayIfMin != null && value.equals(min)) return displayIfMin;
        if (displayIfMax != null && value.equals(max)) return displayIfMax;
        return value + suffix;
    }

    public NumberSetting withSuffix(String suffix) {
        this.suffix = java.util.Objects.requireNonNull(suffix, "suffix");
        return this;
    }

    public Number getMinReplace(Number replacement) {
        return displayIfMin != null && value.equals(min) ? replacement : value;
    }

    public Number getMaxReplace(Number replacement) {
        return displayIfMax != null && value.equals(max) ? replacement : value;
    }

    public float getFloat() { return value.floatValue(); }
    public int getInt() { return value.intValue(); }
    public double getDouble() { return value.doubleValue(); }
    public long getLong() { return value.longValue(); }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value);
    }

    @Override
    public void fromJson(JsonElement element) {
        if (element == null || !element.isJsonPrimitive()) return;
        set(switch (defaultValue) {
            case Integer ignored -> element.getAsInt();
            case Long ignored -> element.getAsLong();
            case Float ignored -> element.getAsFloat();
            default -> element.getAsDouble();
        });
    }
}