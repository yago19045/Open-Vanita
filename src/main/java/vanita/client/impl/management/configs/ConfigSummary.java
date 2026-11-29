package vanita.client.impl.management.configs;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import vanita.client.impl.modules.Module.Category;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What a config holds, read from its JSON alone (nothing is applied): what is on and which category leads, which
 * anticheat its modes are set for, a few key values, the theme colours and every module with its settings.
 */
public record ConfigSummary(boolean valid, int modules, int enabled, Category dominant, int dominantPercent,
                            List<Count> anticheats, List<Line> highlights, Integer guiTheme,
                            List<ModuleInfo> details) {

    public record Count(String name, int count) {}

    public record Line(String label, String value) {}

    /** {@code enabled} is null when the config does not hold the module's on/off. */
    public record ModuleInfo(String name, Boolean enabled, List<Line> settings) {}

    private static final String[] ANTICHEATS = {"Grim", "NCP", "Strict", "2b2t", "Vanilla"};

    /** Module, setting path, label. */
    private static final String[][] HIGHLIGHTS = {
            {"KillAura", "Range", "KillAura Range"},
            {"AutoCrystal", "Place/PlaceRange", "AC Place"},
            {"AutoCrystal", "Break/BreakRange", "AC Break"},
            {"AutoCrystal", "Grim", "AC Grim"},
            {"AntiCheat", "MovementSync", "MovementSync"},
            {"Velocity", "Mode", "Velocity"},
            {"Speed", "Mode", "Speed"},
            {"NoSlow", "Strict/Mode", "NoSlow"},
            {"Criticals", "Mode", "Criticals"},
    };

    public static ConfigSummary invalid() {
        return new ConfigSummary(false, 0, 0, null, 0, List.of(), List.of(), null, List.of());
    }

    public static ConfigSummary read(Path file, Map<String, Category> categories) {
        try (Reader reader = Files.newBufferedReader(file)) {
            return of(JsonParser.parseReader(reader).getAsJsonObject(), categories);
        } catch (Exception e) {
            return invalid();
        }
    }

    public static ConfigSummary of(JsonObject root, Map<String, Category> categories) {
        int enabled = 0;
        int totalModules = 0;
        Map<Category, Integer> byCategory = new EnumMap<>(Category.class);
        Map<String, Integer> anticheats = new LinkedHashMap<>();
        List<ModuleInfo> details = new ArrayList<>();
        for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
            if (!entry.getValue().isJsonObject()) continue;
            String rawKey = entry.getKey();
            if (rawKey.equalsIgnoreCase("client") || rawKey.equalsIgnoreCase("category")) continue;
            totalModules++;
            String canonical = ConfigAliases.canonicalModuleName(rawKey);
            JsonObject module = entry.getValue().getAsJsonObject();
            Boolean on = module.has("enabled") ? module.get("enabled").getAsBoolean() : null;
            if (Boolean.TRUE.equals(on)) {
                enabled++;
                Category category = categories.get(canonical);
                if (category == null) category = categories.get(rawKey);
                if (category != null) byCategory.merge(category, 1, Integer::sum);
            }
            JsonObject settings = module.has("settings") && module.get("settings").isJsonObject() ? module.getAsJsonObject("settings") : new JsonObject();
            List<Line> lines = new ArrayList<>();
            for (Map.Entry<String, JsonElement> setting : settings.entrySet()) {
                lines.add(new Line(setting.getKey(), format(setting.getValue())));
                if (!Boolean.FALSE.equals(on) && !isGroup(settings, setting.getKey())) {
                    countAnticheat(setting.getKey(), setting.getValue(), anticheats);
                }
            }
            details.add(new ModuleInfo(canonical, on, lines));
        }
        Category dominant = null;
        int best = 0;
        for (Map.Entry<Category, Integer> e : byCategory.entrySet()) {
            if (e.getValue() > best) {
                best = e.getValue();
                dominant = e.getKey();
            }
        }
        int percent = enabled == 0 ? 0 : Math.round(100f * best / enabled);
        List<Count> counts = anticheats.entrySet().stream()
                .filter(e -> e.getValue() > 0)
                .sorted((a, b) -> b.getValue() - a.getValue())
                .map(e -> new Count(e.getKey(), e.getValue()))
                .toList();
        List<Line> highlights = new ArrayList<>();
        for (String[] h : HIGHLIGHTS) {
            JsonElement value = setting(root, h[0], h[1]);
            if (value != null) highlights.add(new Line(h[2], format(value)));
        }
        return new ConfigSummary(true, totalModules, enabled, dominant, percent, counts, highlights,
                rgba(setting(root, "GUI", "Theme")), details);
    }

    private static void countAnticheat(String path, JsonElement value, Map<String, Integer> counts) {
        if (!value.isJsonPrimitive()) return;
        JsonPrimitive p = value.getAsJsonPrimitive();
        String name = path.substring(path.lastIndexOf('/') + 1);
        for (String ac : ANTICHEATS) {
            boolean hit = p.isString() ? p.getAsString().toLowerCase(Locale.ROOT).contains(ac.toLowerCase(Locale.ROOT))
                    : p.isBoolean() && p.getAsBoolean() && name.equalsIgnoreCase(ac);
            if (hit) counts.merge(ac, 1, Integer::sum);
        }
    }

    /** A group's key holds whether it is unfolded, not a toggle: another setting's path goes through it. */
    private static boolean isGroup(JsonObject settings, String key) {
        String prefix = key + "/";
        for (String other : settings.keySet()) {
            if (other.startsWith(prefix)) return true;
        }
        return false;
    }

    private static JsonElement setting(JsonObject root, String module, String path) {
        JsonObject m = ConfigAliases.findModuleObject(root, module);
        if (m == null || !m.has("settings") || !m.get("settings").isJsonObject()) return null;
        JsonObject settings = m.getAsJsonObject("settings");
        if (settings.has(path)) return settings.get(path);
        for (Map.Entry<String, JsonElement> e : settings.entrySet()) {
            if (e.getKey().equalsIgnoreCase(path)) return e.getValue();
            int idx = e.getKey().lastIndexOf('/');
            String sub = idx >= 0 ? e.getKey().substring(idx + 1) : e.getKey();
            if (sub.equalsIgnoreCase(path)) return e.getValue();
        }
        return null;
    }

    private static Integer rgba(JsonElement color) {
        if (color == null) return null;
        if (color.isJsonObject() && color.getAsJsonObject().has("rgba")) return color.getAsJsonObject().get("rgba").getAsInt();
        if (color.isJsonPrimitive() && color.getAsJsonPrimitive().isNumber()) return color.getAsInt();
        return null;
    }

    /** A setting's value as one short line: on/off, numbers as written, colours as #RRGGBB. */
    public static String format(JsonElement value) {
        Integer color = value.isJsonObject() ? rgba(value) : null;
        if (color != null) return String.format("#%06X", color & 0xFFFFFF);
        if (value.isJsonPrimitive()) {
            JsonPrimitive p = value.getAsJsonPrimitive();
            if (p.isBoolean()) return p.getAsBoolean() ? "on" : "off";
            return p.getAsString();
        }
        if (value.isJsonArray()) return value.getAsJsonArray().size() + " items";
        return "...";
    }
}
