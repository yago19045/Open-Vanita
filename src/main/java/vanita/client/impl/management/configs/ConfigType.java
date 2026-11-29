package vanita.client.impl.management.configs;

import vanita.client.impl.modules.Module.Category;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.setting.settings.ColorSetting;

import java.util.Locale;
import java.util.Set;

/**
 * What a config holds (Mio's preset categories): each type is a folder of its own under configs/ and a filter on what
 * is written. Loading goes through the same filter, so a Visuals config never touches KillAura or AntiCheat, even a
 * file written before the filter was this strict.
 */
public enum ConfigType {
    ALL("All"), MODULES("Modules"), VISUALS("Visuals"), COLORS("Colors"), BINDS("Binds");

    /** Client modules a Visuals config holds; AntiCheat and the like stay out of it. */
    private static final Set<String> VISUAL_CLIENT_MODULES = Set.of("Font", "GUI", "HUD", "Notification");
    /** Settings of the other modules a Visuals config holds, besides the colours. */
    private static final Set<String> VISUAL_SETTINGS = Set.of("render", "linewidth", "colormode", "rendermode");

    private final String label;

    ConfigType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public String folder() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** By label or name, any case; null when there is no such type. */
    public static ConfigType byName(String name) {
        for (ConfigType type : values()) {
            if (type.label.equalsIgnoreCase(name) || type.name().equalsIgnoreCase(name)) return type;
        }
        return null;
    }

    /** Render and HUD modules, and the client modules that only change how the client looks. */
    public static boolean visual(Category category, String module) {
        return category == Category.RENDER || category == Category.HUD || VISUAL_CLIENT_MODULES.contains(module);
    }

    /** What a Modules config leaves out: the HUD elements and the font. */
    private static boolean modules(Category category, String module) {
        return category != Category.HUD && !module.equals("Font");
    }

    /** Whether a module's on/off goes in. */
    public boolean keepsEnabled(Category category, String module) {
        return switch (this) {
            case ALL -> true;
            case MODULES -> modules(category, module);
            case VISUALS -> visual(category, module);
            case COLORS, BINDS -> false;
        };
    }

    /** Whether {@code setting} goes in; {@code moduleBind} is the module's own Bind or Bind Mode. */
    public boolean keeps(Category category, String module, Setting<?> setting, boolean moduleBind) {
        boolean color = setting instanceof ColorSetting;
        return switch (this) {
            case ALL -> true;
            case MODULES -> modules(category, module) && !color && !moduleBind;
            case VISUALS -> visual(category, module) ? !moduleBind : color || VISUAL_SETTINGS.contains(setting.getName().toLowerCase(Locale.ROOT));
            case COLORS -> color;
            case BINDS -> moduleBind;
        };
    }
}
