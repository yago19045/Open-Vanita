package vanita.client.impl.setting.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.Getter;
import lombok.Setter;
import vanita.client.impl.color.AccentColor;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.theme.ClientThemeStore;
import vanita.client.impl.theme.Shade;

import java.awt.Color;
import java.util.function.BooleanSupplier;

public class ColorSetting extends Setting<Color> {

    private static final float RAINBOW_SPEED = 4000f;

    @Getter @Setter private boolean allowAlpha;
    @Getter @Setter private boolean rainbow;
    @Getter @Setter private boolean useAccent;
    /** Follows the GUI module's Theme colour, keeping this setting's own alpha. On by default: a fresh client has every colour synced. */
    @Getter @Setter private boolean sync = true;
    /** How this setting varies the theme colour while a client theme locks colours. */
    @Getter private Shade shade = Shade.NONE;
    private final float hueOffset;

    public ColorSetting(String name, String description, BooleanSupplier visibility, Color defaultValue, boolean allowAlpha) {
        super(name, description, visibility, defaultValue);
        this.allowAlpha = allowAlpha;
        this.hueOffset = (Math.abs(name.hashCode()) % 1000) / 1000f;
    }

    public ColorSetting(String name, String description, Color defaultValue, boolean allowAlpha) {
        this(name, description, null, defaultValue, allowAlpha);
    }

    public ColorSetting(String name, String description, Color defaultValue) {
        this(name, description, null, defaultValue, true);
    }

    public Color getRaw() {
        return value;
    }

    /** Whether Sync can apply: the Theme colour itself has nothing to follow. */
    public boolean canSync() {
        return GUI.INSTANCE == null || GUI.INSTANCE.theme != this;
    }

    /** Marks how this colour varies the theme colour; chain it before {@code .in(group)}. */
    public ColorSetting shade(Shade shade) {
        this.shade = shade == null ? Shade.NONE : shade;
        return this;
    }

    /** True while a client theme shows the theme colour here; only the alpha is this setting's own. */
    public boolean isLocked() {
        return ClientThemeStore.active().locksColours();
    }

    @Override
    public Color get() {
        if (isLocked()) return shade.apply(AccentColor.get(255), allowAlpha ? value.getAlpha() : 255);
        if (sync && GUI.INSTANCE != null && canSync()) {
            // The shade keeps synced colours apart (text on its background, bedrock vs obsidian), as the theme lock does.
            return shade.apply(GUI.INSTANCE.theme.get(), allowAlpha ? value.getAlpha() : 255);
        }
        if (useAccent) {
            return AccentColor.get(allowAlpha ? value.getAlpha() : 255);
        }
        if (!rainbow) return value;
        float base = (System.currentTimeMillis() % (long) RAINBOW_SPEED) / RAINBOW_SPEED;
        float hue = (base + hueOffset) % 1f;
        Color c = Color.getHSBColor(hue, 1f, 1f);
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), allowAlpha ? value.getAlpha() : 255);
    }

    public int getRGB() {
        return get().getRGB();
    }

    @Override
    public void reset() {
        this.rainbow = false;
        this.useAccent = false;
        this.sync = true;
        super.reset();
    }

    @Override
    public JsonElement toJson() {
        JsonObject obj = new JsonObject();
        obj.addProperty("rgba", value.getRGB());
        obj.addProperty("rainbow", rainbow);
        obj.addProperty("useAccent", useAccent);
        obj.addProperty("sync", sync);
        return obj;
    }

    @Override
    public void fromJson(JsonElement element) {
        if (element == null) return;
        if (element.isJsonObject()) {
            JsonObject obj = element.getAsJsonObject();
            if (obj.has("rainbow")) this.rainbow = obj.get("rainbow").getAsBoolean();
            if (obj.has("useAccent")) this.useAccent = obj.get("useAccent").getAsBoolean();
            if (obj.has("sync")) this.sync = obj.get("sync").getAsBoolean();
            if (obj.has("rgba")) {
                JsonElement rgbaEl = obj.get("rgba");
                if (rgbaEl.isJsonArray()) {
                    com.google.gson.JsonArray arr = rgbaEl.getAsJsonArray();
                    int r = arr.size() > 0 ? arr.get(0).getAsInt() : 255;
                    int g = arr.size() > 1 ? arr.get(1).getAsInt() : 255;
                    int b = arr.size() > 2 ? arr.get(2).getAsInt() : 255;
                    int a = arr.size() > 3 ? arr.get(3).getAsInt() : 255;
                    set(new Color(r, g, b, a));
                } else if (rgbaEl.isJsonPrimitive()) {
                    set(new Color(rgbaEl.getAsInt(), true));
                }
            }
        } else if (element.isJsonArray()) {
            com.google.gson.JsonArray arr = element.getAsJsonArray();
            int r = arr.size() > 0 ? arr.get(0).getAsInt() : 255;
            int g = arr.size() > 1 ? arr.get(1).getAsInt() : 255;
            int b = arr.size() > 2 ? arr.get(2).getAsInt() : 255;
            int a = arr.size() > 3 ? arr.get(3).getAsInt() : 255;
            set(new Color(r, g, b, a));
        } else if (element.isJsonPrimitive()) {
            set(new Color(element.getAsInt(), true));
        }
    }
}