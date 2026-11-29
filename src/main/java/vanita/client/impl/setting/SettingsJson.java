package vanita.client.impl.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import vanita.client.impl.management.configs.ConfigAliases;

import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * A module's "settings" object, keyed by {@link Setting#getPath()}. Top-level settings keep
 * their plain name as the key, so configs written before settings had parents still load.
 */
public final class SettingsJson {

    private SettingsJson() {}

    public static JsonObject write(List<? extends Setting<?>> settings, BiConsumer<Setting<?>, Exception> onError) {
        JsonObject out = new JsonObject();
        for (Setting<?> setting : settings) {
            try {
                out.add(setting.getPath(), setting.toJson());
            } catch (Exception e) {
                onError.accept(setting, e);
            }
        }
        return out;
    }

    public static void read(JsonObject in, List<? extends Setting<?>> settings, BiConsumer<Setting<?>, Exception> onError) {
        read(in, settings, null, setting -> true, onError);
    }

    public static void read(JsonObject in, List<? extends Setting<?>> settings, Predicate<Setting<?>> keep, BiConsumer<Setting<?>, Exception> onError) {
        read(in, settings, null, keep, onError);
    }

    /** Only the settings {@code keep} lets through; {@code settings} is every setting of the module. */
    public static void read(JsonObject in, List<? extends Setting<?>> settings, String moduleName, Predicate<Setting<?>> keep, BiConsumer<Setting<?>, Exception> onError) {
        Set<String> paths = settings.stream().map(Setting::getPath).collect(Collectors.toSet());
        String modName = moduleName != null ? moduleName : (!settings.isEmpty() && settings.get(0).getModule() != null ? settings.get(0).getModule().getName() : null);
        for (Setting<?> setting : settings) {
            if (!keep.test(setting)) continue;
            JsonElement value = ConfigAliases.findSetting(in, setting, modName, paths);
            if (value == null) continue;
            try {
                setting.fromJson(ConfigAliases.adaptSettingValue(setting, value));
            } catch (Exception e) {
                onError.accept(setting, e);
            }
        }
    }
}
