package vanita.client.impl.management.managers;

import vanita.client.impl.modules.categories.misc.MultiTask;
import com.google.gson.*;
import lombok.Getter;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.EntryPoint;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.configs.ConfigAliases;
import vanita.client.impl.management.configs.ConfigFiles;
import vanita.client.impl.management.configs.ConfigType;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.setting.SettingsJson;
import vanita.client.impl.util.keyboard.BindMode;
import vanita.client.impl.util.log.Log;
import net.minecraft.client.Minecraft;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;

/**
 * Configs by type (Mio's presets): configs/all, modules, visuals, colors and binds. Only an All config is the active
 * one, saved on shutdown; the other types, and a specific load, are applied over it.
 */
public class ConfigManager {

    public static final String DEFAULT_CONFIG = "default";
    public static final String AUTOSAVE_CONFIG = "autosave";

    private final ConfigFiles files;
    private final Path activeConfigFile;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    @Getter
    private String currentConfig = DEFAULT_CONFIG;
    private final Deque<Undo> undo = new ArrayDeque<>();
    /** Every module as built, before any config loaded: what a first start looks like. */
    private JsonObject factory;

    /** What {@code .config undo} puts back. */
    private sealed interface Undo {
        record Load(String name, JsonObject state, String active) implements Undo {}
        record Save(ConfigType type, String name, String previous) implements Undo {}
        record Delete(ConfigType type, String name, String content) implements Undo {}
        record Rename(ConfigType type, String from, String to) implements Undo {}
    }

    private static final int MAX_UNDO = 20;

    public ConfigManager() {
        Path base = Minecraft.getInstance().gameDirectory.toPath().resolve(EntryPoint.MOD_ID);
        this.files = new ConfigFiles(base.resolve("configs"));
        this.activeConfigFile = base.resolve("active_config.txt");
        try {
            files.createDirectories();
            for (String name : files.migrate()) {
                Log.warn("Config {} left in configs/: all/{}.json already exists", name, name);
            }
        } catch (IOException e) {
            Log.error("Failed to prepare the config folders", e);
        }
    }

    public ConfigFiles files() {
        return files;
    }

    public void registerLifecycle() {
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            save(ConfigType.ALL, AUTOSAVE_CONFIG);
            Log.info("{} session autosaved on shutdown", EntryPoint.name());
        });
    }

    /** Makes {@code name} the active All config, written to active_config.txt at once rather than on shutdown. */
    public void setCurrentConfig(String name) {
        if (invalid(name)) return;
        currentConfig = name;
        writeActiveConfig(name);
    }

    public boolean exists(String name) {
        return exists(ConfigType.ALL, name);
    }

    public boolean exists(ConfigType type, String name) {
        return files.exists(type, name);
    }

    public List<String> list() {
        return list(ConfigType.ALL);
    }

    public List<String> list(ConfigType type) {
        return files.names(type).stream()
                .filter(name -> !name.equalsIgnoreCase(AUTOSAVE_CONFIG))
                .toList();
    }

    public boolean create(String name) {
        if (invalid(name) || exists(name)) return false;
        currentConfig = name;
        write(ConfigType.ALL, name);
        writeActiveConfig(name);
        return true;
    }

    public boolean delete(String name) {
        return delete(ConfigType.ALL, name);
    }

    public boolean delete(ConfigType type, String name) {
        if (invalid(name)) return false;
        boolean deleted;
        try {
            String content = text(type, name);
            deleted = files.delete(type, name);
            if (deleted) remember(new Undo.Delete(type, name, content));
        } catch (IOException e) {
            Log.error("Failed to delete config {}/{}", type.folder(), name, e);
            return false;
        }
        // No active config until one is loaded or saved: the shutdown save would otherwise bring the deleted config
        // back, or write its state over the default. The next start loads the default.
        if (deleted && type == ConfigType.ALL && name.equalsIgnoreCase(currentConfig)) {
            currentConfig = null;
            writeActiveConfig(DEFAULT_CONFIG);
        }
        return deleted;
    }

    public boolean rename(ConfigType type, String from, String to) {
        if (!move(type, from, to)) return false;
        remember(new Undo.Rename(type, from, to));
        return true;
    }

    private boolean move(ConfigType type, String from, String to) {
        if (invalid(from) || invalid(to)) return false;
        try {
            if (!files.rename(type, from, to)) return false;
        } catch (IOException e) {
            Log.error("Failed to rename config {}/{}", type.folder(), from, e);
            return false;
        }
        if (type == ConfigType.ALL && from.equalsIgnoreCase(currentConfig)) {
            currentConfig = to;
            writeActiveConfig(to);
        }
        return true;
    }

    /** The active config, without an undo step: the shutdown save and the save before switching. */
    public void save() {
        write(ConfigType.ALL, currentConfig);
    }

    public void save(String name) {
        save(ConfigType.ALL, name);
    }

    public void save(ConfigType type, String name) {
        if (invalid(name)) return;
        String previous = text(type, name);
        write(type, name);
        remember(new Undo.Save(type, name, previous));
    }

    private void write(ConfigType type, String name) {
        if (invalid(name)) return;
        Path file = files.file(type, name);
        try (Writer writer = Files.newBufferedWriter(file)) {
            gson.toJson(state(type), writer);
            Log.info("Config saved to {}", file);
        } catch (IOException e) {
            Log.error("Failed to save config", e);
        }
    }

    /** What a config of {@code type} holds right now. */
    public JsonObject state(ConfigType type) {
        JsonObject root = new JsonObject();
        // Both sets: the GrimV3 versions keep their settings while the normal ones show, and the other way round.
        for (Module module : Manager.MODULE.all()) {
            JsonObject moduleObj = moduleState(module, type);
            if (moduleObj.size() > 0) root.add(module.getConfigKey(), moduleObj);
        }
        return root;
    }

    /** Exports current live state of {@code type} as a JSON string. */
    public String exportState(ConfigType type) {
        return gson.toJson(state(type));
    }

    private static JsonObject moduleState(Module module, ConfigType type) {
        Module.Category category = module.getCategory();
        JsonObject moduleObj = new JsonObject();
        if (type.keepsEnabled(category, module.getName())) moduleObj.addProperty("enabled", module.isEnabled());
        List<Setting<?>> kept = module.getSettings().stream()
                .filter(setting -> keeps(type, module, setting))
                .toList();
        if (!kept.isEmpty()) {
            moduleObj.add("settings", SettingsJson.write(kept, (setting, e) ->
                    Log.error("Failed to save setting {} of module {}", setting.getPath(), module.getName(), e)));
        }
        return moduleObj;
    }

    private static boolean keeps(ConfigType type, Module module, Setting<?> setting) {
        boolean bind = setting == module.bind || setting == module.bindMode;
        // A shared bind belongs to the normal version: it is saved and loaded there only.
        if (bind && module.getBindOwner() != null) return false;
        return type.keeps(module.getCategory(), module.getName(), setting, bind);
    }

    /** One module's on/off and settings, for {@code .config export}: its bind stays yours. */
    public String exportModule(Module module) {
        JsonObject out = moduleState(module, ConfigType.ALL);
        JsonObject settings = out.getAsJsonObject("settings");
        if (settings != null) {
            settings.remove(module.bind.getPath());
            settings.remove(module.bindMode.getPath());
        }
        out.addProperty("module", module.getName());
        return Base64.getEncoder().encodeToString(out.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** @return the module an {@link #exportModule} string held; throws when it is not one */
    public Module importModule(String encoded) {
        JsonObject in = JsonParser.parseString(new String(Base64.getDecoder().decode(encoded.trim()), StandardCharsets.UTF_8)).getAsJsonObject();
        Module module = Manager.MODULE.getModuleByName(in.get("module").getAsString());
        if (module == null) throw new IllegalArgumentException("No such module");
        loadModule(module, in, ConfigType.ALL);
        return module;
    }

    /** @return what was put back, or null when there is nothing to undo */
    public String undo() {
        Undo action = undo.pollFirst();
        if (action == null) return null;
        try {
            return switch (action) {
                case Undo.Load load -> {
                    applyRoot(ConfigType.ALL, load.state(), module -> true, false);
                    currentConfig = load.active();
                    if (currentConfig != null) writeActiveConfig(currentConfig);
                    yield "Restored the state before loading " + load.name();
                }
                case Undo.Save save -> {
                    if (save.previous() == null) files.delete(save.type(), save.name());
                    else Files.writeString(files.file(save.type(), save.name()), save.previous());
                    yield "Restored " + save.name() + " as it was before saving";
                }
                case Undo.Delete delete -> {
                    Files.writeString(files.file(delete.type(), delete.name()), delete.content());
                    yield "Restored deleted config " + delete.name();
                }
                case Undo.Rename rename -> {
                    move(rename.type(), rename.to(), rename.from());
                    yield "Renamed " + rename.to() + " back to " + rename.from();
                }
            };
        } catch (IOException e) {
            Log.error("Failed to undo", e);
            return "Failed to undo";
        }
    }

    private void remember(Undo action) {
        undo.addFirst(action);
        while (undo.size() > MAX_UNDO) undo.removeLast();
    }

    /** The file as text; null when it does not exist or cannot be read. */
    private String text(ConfigType type, String name) {
        try {
            return exists(type, name) ? Files.readString(files.file(type, name)) : null;
        } catch (IOException e) {
            Log.error("Failed to read config {}/{}", type.folder(), name, e);
            return null;
        }
    }

    public void load() {
        factory = state(ConfigType.ALL);
        if (exists(ConfigType.ALL, AUTOSAVE_CONFIG)) {
            currentConfig = AUTOSAVE_CONFIG;
        } else {
            String active = readActiveConfig();
            if (active != null && !ConfigFiles.validName(active)) {
                Log.warn("Active config '{}' is not a valid config name, using {}", active, DEFAULT_CONFIG);
            } else if (active != null && exists(active)) {
                currentConfig = active;
            }
        }
        if (!exists(DEFAULT_CONFIG)) {
            write(ConfigType.ALL, DEFAULT_CONFIG);
            Log.info("Created default config");
        }
        apply(ConfigType.ALL, currentConfig, module -> true, true);
    }

    /**
     * Puts every module back as it was on the first start: settings, binds and on/off state from before any config
     * loaded. The active config stays the active one, so the next save writes the defaults into it; undo brings the
     * state before back.
     *
     * @return false when the startup state was never taken
     */
    public boolean resetToDefaults() {
        if (factory == null) return false;
        JsonObject before = state(ConfigType.ALL);
        String active = currentConfig;
        applyRoot(ConfigType.ALL, factory.deepCopy(), module -> true, true);
        remember(new Undo.Load("defaults", before, active));
        return true;
    }

    public boolean load(String name) {
        return load(ConfigType.ALL, name);
    }

    /**
     * The whole file; an All config becomes the active one.
     */
    public boolean load(ConfigType type, String name) {
        JsonObject before = state(ConfigType.ALL);
        String active = currentConfig;
        boolean loaded = apply(type, name, module -> true, type == ConfigType.ALL) >= 0;
        if (loaded) remember(new Undo.Load(name, before, active));
        return loaded;
    }

    /**
     * Only the modules {@code only} lets through; the active config stays as it is.
     *
     * @return how many modules matched, or -1 when the config could not be loaded
     */
    public int loadSpecific(ConfigType type, String name, Predicate<Module> only) {
        JsonObject before = state(ConfigType.ALL);
        int applied = apply(type, name, only, false);
        if (applied > 0) remember(new Undo.Load(name, before, currentConfig));
        return applied;
    }

    /** @return how many modules matched, or -1 when the config could not be loaded */
    private int apply(ConfigType type, String name, Predicate<Module> only, boolean makeActive) {
        if (invalid(name)) return -1;
        Path configFile = files.file(type, name);
        if (!Files.exists(configFile)) {
            Log.info("No config file found for {}/{}", type.folder(), name);
            return -1;
        }
        try (Reader reader = Files.newBufferedReader(configFile)) {
            int applied = applyRoot(type, JsonParser.parseReader(reader).getAsJsonObject(), only, makeActive);
            if (makeActive) {
                currentConfig = name;
                writeActiveConfig(name);
            }
            Log.info("Config loaded from {}", configFile);
            return applied;
        } catch (Exception e) {
            Log.error("Failed to load config", e);
            return -1;
        }
    }

    private int applyRoot(ConfigType type, JsonObject root, Predicate<Module> only, boolean makeActive) {
        int applied = 0;
        // Both sets; AntiCheat first, so its Mode picks the shown set before a module of either set loads "enabled".
        for (Module module : loadOrder(Manager.MODULE.all())) {
            if (!only.test(module)) continue;
            JsonObject moduleObj = ConfigAliases.findModuleObject(root, module.getConfigKey());
            // An active config is the whole state: a module or setting it lacks is reset, not kept from the
            // config before (a config saved before the module existed, or one written by hand).
            if (makeActive) {
                JsonObject settings = moduleObj != null && moduleObj.has("settings") && moduleObj.get("settings").isJsonObject()
                        ? moduleObj.getAsJsonObject("settings") : new JsonObject();
                java.util.Set<String> paths = module.getSettings().stream().map(Setting::getPath).collect(java.util.stream.Collectors.toSet());
                for (Setting<?> setting : module.getSettings()) {
                    if (setting == module.bind || setting == module.bindMode) continue;
                    if (!ConfigAliases.hasSetting(settings, setting, module.getName(), paths)) {
                        try {
                            setting.reset();
                        } catch (Throwable t) {
                            Log.error("Failed to reset setting {} of module {}", setting.getPath(), module.getName(), t);
                        }
                    }
                }
                if (moduleObj == null || !moduleObj.has("enabled")) {
                    if (module.restoresEnabled() && module.isEnabled() != module.enabledByDefault()) {
                        try {
                            module.toggle();
                        } catch (Throwable t) {
                            Log.error("Failed to default toggle module {}", module.getName(), t);
                        }
                    }
                }
            }
            if (moduleObj == null) continue;
            // One module failing must not stop the rest loading: whatever is left unloaded is saved back over
            // the config as defaults on shutdown.
            applied++;
            try {
                loadModule(module, moduleObj, type);
            } catch (Exception e) {
                Log.error("Failed to load module {}", module.getName(), e);
            }
        }
        if (type == ConfigType.ALL || type == ConfigType.MODULES) {
            // A config from before AntiCheat: the modules' old Grim toggles move there.
            if (AntiCheat.INSTANCE != null && only.test(AntiCheat.INSTANCE)) AntiCheat.INSTANCE.migrate(root);
            // A config from before the central MultiTask: the modules' own eating toggles move there.
            if (MultiTask.INSTANCE != null && only.test(MultiTask.INSTANCE)) MultiTask.INSTANCE.migrate(root);
        }
        return applied;
    }

    /** The modules in the order a config loads them: AntiCheat first, the rest in registration order. */
    static List<Module> loadOrder(List<Module> modules) {
        List<Module> order = new ArrayList<>(modules.size());
        for (Module module : modules) {
            if (module instanceof AntiCheat) order.add(module);
        }
        for (Module module : modules) {
            if (!(module instanceof AntiCheat)) order.add(module);
        }
        return order;
    }

    /** Logs and rejects a name that cannot be a config file name. */
    private static boolean invalid(String name) {
        if (ConfigFiles.validName(name)) return false;
        Log.warn("Invalid config name: {}", name);
        return true;
    }

    private static void loadModule(Module module, JsonObject moduleObj, ConfigType type) {
        // settings first, so onEnable() runs with the loaded values
        if (moduleObj.has("settings") && moduleObj.get("settings").isJsonObject()) {
            SettingsJson.read(moduleObj.getAsJsonObject("settings"), module.getSettings(), module.getName(), setting -> keeps(type, module, setting), (setting, e) ->
                    Log.error("Failed to load setting {} of module {}", setting.getPath(), module.getName(), e));
        }

        // Support Mio/Zio "key", "state", "drawn" directly on the module object
        if (moduleObj.has("key") && moduleObj.get("key").isJsonPrimitive()) {
            try {
                module.bind.setKey(moduleObj.get("key").getAsInt());
            } catch (Exception ignored) {}
        }
        if (moduleObj.has("state") && moduleObj.get("state").isJsonPrimitive()) {
            String state = moduleObj.get("state").getAsString();
            if ("hold".equalsIgnoreCase(state)) module.bindMode.set(BindMode.Hold);
            else if ("reverse".equalsIgnoreCase(state)) module.bindMode.set(BindMode.Reverse);
            else module.bindMode.set(BindMode.Toggle);
        }
        if (moduleObj.has("drawn") && moduleObj.get("drawn").isJsonPrimitive()) {
            try {
                module.setDrawn(moduleObj.get("drawn").getAsBoolean());
            } catch (Exception ignored) {}
        }

        if (moduleObj.has("enabled") && type.keepsEnabled(module.getCategory(), module.getName())) {
            boolean enabled = moduleObj.get("enabled").getAsBoolean();
            // a Hold module is only on while its bind is held, a Reverse one only while it isn't
            if (module.bindMode.get() == BindMode.Hold || !module.restoresEnabled()) enabled = false;
            else if (module.bindMode.get() == BindMode.Reverse) enabled = true;
            if (enabled != module.isEnabled()) {
                try {
                    module.toggle();
                } catch (Throwable t) {
                    Log.error("Failed to toggle module {} during load", module.getName(), t);
                }
            }
        }
    }

    private String readActiveConfig() {
        try {
            if (Files.exists(activeConfigFile)) {
                String name = Files.readString(activeConfigFile).trim();
                return name.isEmpty() ? null : name;
            }
        } catch (IOException e) {
            Log.error("Failed to read active config marker", e);
        }
        return null;
    }

    private void writeActiveConfig(String name) {
        try {
            Files.writeString(activeConfigFile, name);
        } catch (IOException e) {
            Log.error("Failed to write active config marker", e);
        }
    }
}
