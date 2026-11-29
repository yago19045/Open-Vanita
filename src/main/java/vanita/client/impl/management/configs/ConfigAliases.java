package vanita.client.impl.management.configs;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;

import java.util.*;

/**
 * Universal resolution of module and setting aliases across config formats and presets.
 * Supports legacy, flat, case-varied, and foreign preset naming conventions (e.g. FeetPlace -> Surround).
 */
public final class ConfigAliases {

    private static final Map<String, String> TO_CANONICAL = new HashMap<>();
    private static final Map<String, List<String>> TO_ALIASES = new HashMap<>();

    // Module name aliases
    static {
        registerModuleAlias("Surround", "FeetPlace");
        registerModuleAlias("KillAura", "Aura");
        registerModuleAlias("Speedmine", "SpeedMine");
        registerModuleAlias("BlockHighlight", "BreakHighlight");
        registerModuleAlias("Freelook", "FreeLook");
        registerModuleAlias("FastUse", "FastPlace");
        registerModuleAlias("MainHand", "Mainhand");
        registerModuleAlias("Arrows", "BowAim");
        registerModuleAlias("Nametags", "NameTags");
        registerModuleAlias("GUI", "UI");
        registerModuleAlias("Font", "Fonts");
        registerModuleAlias("Notification", "Notifications");
        registerModuleAlias("AntiVoid", "Avoid");
        registerModuleAlias("AutoCraft", "AutoUpgrade");
        registerModuleAlias("AutoTotem", "Offhand");
    }

    private static void registerModuleAlias(String canonical, String... aliases) {
        List<String> list = TO_ALIASES.computeIfAbsent(canonical.toLowerCase(Locale.ROOT), k -> new ArrayList<>());
        for (String alias : aliases) {
            TO_CANONICAL.put(alias.toLowerCase(Locale.ROOT), canonical);
            list.add(alias);
        }
        TO_CANONICAL.put(canonical.toLowerCase(Locale.ROOT), canonical);
    }

    private ConfigAliases() {}

    /** Returns the canonical Vanita module name for a potentially aliased name. */
    public static String canonicalModuleName(String rawName) {
        if (rawName == null) return null;
        return TO_CANONICAL.getOrDefault(rawName.toLowerCase(Locale.ROOT), rawName);
    }

    /** Finds the JsonObject corresponding to the given module in the root config object. */
    public static JsonObject findModuleObject(JsonObject root, String moduleName) {
        if (root == null || moduleName == null) return null;

        // 1. Exact match
        if (root.has(moduleName) && root.get(moduleName).isJsonObject()) {
            return root.getAsJsonObject(moduleName);
        }

        // 2. Case-insensitive exact match
        for (String key : root.keySet()) {
            if (key.equalsIgnoreCase(moduleName) && root.get(key).isJsonObject()) {
                return root.getAsJsonObject(key);
            }
        }

        // 3. Known aliases
        List<String> aliases = TO_ALIASES.get(moduleName.toLowerCase(Locale.ROOT));
        if (aliases != null) {
            for (String alias : aliases) {
                if (root.has(alias) && root.get(alias).isJsonObject()) {
                    return root.getAsJsonObject(alias);
                }
                for (String key : root.keySet()) {
                    if (key.equalsIgnoreCase(alias) && root.get(key).isJsonObject()) {
                        return root.getAsJsonObject(key);
                    }
                }
            }
        }

        // 4. Reverse canonical lookup
        String canonical = TO_CANONICAL.get(moduleName.toLowerCase(Locale.ROOT));
        if (canonical != null && !canonical.equalsIgnoreCase(moduleName)) {
            return findModuleObject(root, canonical);
        }

        return null;
    }

    /** Checks if a setting has a value in the module's settings JsonObject. */
    public static boolean hasSetting(JsonObject in, Setting<?> setting, String moduleName) {
        return hasSetting(in, setting, moduleName, null);
    }

    public static boolean hasSetting(JsonObject in, Setting<?> setting, String moduleName, Set<String> paths) {
        return findSetting(in, setting, moduleName, paths) != null;
    }

    public static JsonElement findSetting(JsonObject in, Setting<?> setting, String moduleName) {
        return findSetting(in, setting, moduleName, null);
    }

    /** Finds the JsonElement for a setting in the settings JsonObject, resolving paths and aliases. */
    public static JsonElement findSetting(JsonObject in, Setting<?> setting, String moduleName, Set<String> paths) {
        if (in == null || setting == null) return null;

        String path = setting.getPath();
        String name = setting.getName();

        // 1. Exact path
        if (in.has(path)) return in.get(path);

        // 2. Case-insensitive path
        for (Map.Entry<String, JsonElement> entry : in.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(path)) return entry.getValue();
        }

        // 3. Known module-specific aliases (e.g. "AutoDisable/Jump" -> "Jump", "Grim/PlaceDelay" -> "PlaceDelay")
        List<String> settingAliases = getSettingAliases(moduleName, path, name);
        for (String alias : settingAliases) {
            if (in.has(alias) && (paths == null || !paths.contains(alias) || alias.equalsIgnoreCase(path))) {
                return in.get(alias);
            }
            for (Map.Entry<String, JsonElement> entry : in.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(alias) && (paths == null || !paths.contains(entry.getKey()) || entry.getKey().equalsIgnoreCase(path))) {
                    return entry.getValue();
                }
            }
        }

        // 4. Moved / ambiguous check: if setting moved to/from a group, find matching key where exactly one key fits and no other setting in paths claims it
        JsonElement found = null;
        for (Map.Entry<String, JsonElement> entry : in.entrySet()) {
            String key = entry.getKey();
            if (paths != null && paths.contains(key)) continue;
            int idx = key.lastIndexOf('/');
            String sub = idx >= 0 ? key.substring(idx + 1) : key;
            if (sub.equalsIgnoreCase(name)) {
                if (found != null) return null; // ambiguous!
                found = entry.getValue();
            }
        }
        if (found != null) return found;

        return null;
    }

    /** Adapts a JsonElement value if needed (e.g. boolean to enum, string to boolean). */
    public static JsonElement adaptSettingValue(Setting<?> setting, JsonElement value) {
        if (setting == null || value == null) return value;

        if (setting instanceof EnumSetting) {
            // e.g. Sequential in Surround: true -> "Strong", false -> "None"
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
                return new JsonPrimitive(value.getAsBoolean() ? "Strong" : "None");
            }
        }

        if (setting instanceof BooleanSetting) {
            // e.g. Instant in AutoCrystal: "off" -> false, "instant" -> true
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
                String str = value.getAsString();
                if ("off".equalsIgnoreCase(str) || "false".equalsIgnoreCase(str)) {
                    return new JsonPrimitive(false);
                } else {
                    return new JsonPrimitive(true);
                }
            }
        }

        return value;
    }

    private static List<String> getSettingAliases(String moduleName, String path, String name) {
        String canon = canonicalModuleName(moduleName);
        List<String> aliases = new ArrayList<>();

        if ("Surround".equalsIgnoreCase(canon)) {
            if (path.contains("Jump") || name.equalsIgnoreCase("Jump")) aliases.add("Jump");
            if (path.contains("Chorus") || name.equalsIgnoreCase("Chorus")) aliases.add("Chorus");
            if (path.contains("Pearl") || name.equalsIgnoreCase("Pearl")) aliases.add("Pearl");
            if (path.contains("RubberBand") || name.equalsIgnoreCase("RubberBand")) aliases.add("RubberBand");
            if (path.contains("Height") || name.equalsIgnoreCase("Height")) aliases.add("Height");
            if (path.contains("Fill") || name.equalsIgnoreCase("Fill")) aliases.add("Fill");
            if (path.contains("Outline") || name.equalsIgnoreCase("Outline")) aliases.add("Outline");
            if (path.contains("LineWidth") || name.equalsIgnoreCase("LineWidth")) aliases.add("LineWidth");
            if (path.contains("FadeTime") || name.equalsIgnoreCase("FadeTime")) aliases.add("FadeTime");
            if (path.contains("Fade") || name.equalsIgnoreCase("Fade")) aliases.add("Fade");
        } else if ("AutoCrystal".equalsIgnoreCase(canon)) {
            if (path.contains("PlaceWallRange") || name.equalsIgnoreCase("PlaceWallRange")) aliases.add("PlaceWallRange");
            else if (path.contains("PlaceRange") || name.equalsIgnoreCase("PlaceRange")) aliases.add("PlaceRange");
            if (path.contains("PlaceDelay") || name.equalsIgnoreCase("PlaceDelay")) aliases.add("PlaceDelay");
            if (path.contains("BreakWallRange") || name.equalsIgnoreCase("BreakWallRange")) aliases.add("BreakWallRange");
            else if (path.contains("BreakRange") || name.equalsIgnoreCase("BreakRange")) aliases.add("BreakRange");
            if (path.contains("BreakDelay") || name.equalsIgnoreCase("BreakDelay")) aliases.add("BreakDelay");
            if (path.contains("Instant") || name.equalsIgnoreCase("Instant")) aliases.add("Instant");
            if (path.contains("Inhibit") || name.equalsIgnoreCase("Inhibit")) aliases.add("Inhibit");
            if (path.contains("MinDamage") || name.equalsIgnoreCase("MinDamage")) aliases.add("MinDamage");
            if (path.contains("MaxSelfBreak") || name.equalsIgnoreCase("MaxSelfBreak")) {
                aliases.add("MaxSelfHit");
                aliases.add("MaxSelfBreak");
            } else if (path.contains("MaxSelf") || name.equalsIgnoreCase("MaxSelf")) {
                aliases.add("MaxSelfPlace");
                aliases.add("MaxSelf");
            }
            if (path.contains("DamageRatio") || name.equalsIgnoreCase("DamageRatio")) aliases.add("DamageRatio");
            if (path.contains("MinBreakDamage") || name.equalsIgnoreCase("MinBreakDamage")) aliases.add("MinBreakDamage");
            if (path.contains("AntiSuicide") || name.equalsIgnoreCase("AntiSuicide")) aliases.add("AntiSuicide");
            if (path.contains("CrystalRange") || name.equalsIgnoreCase("CrystalRange")) aliases.add("CrystalRange");
            if (path.contains("Terrain") || name.equalsIgnoreCase("Terrain")) aliases.add("Terrain");
            if (path.contains("FacePlace/Health") || name.equalsIgnoreCase("Health")) aliases.add("FacePlaceHealth");
            if (path.contains("FacePlace/ArmorThreshold") || name.equalsIgnoreCase("ArmorThreshold")) aliases.add("FacePlaceArmor");
            if (path.contains("FacePlace/DamageSync") || name.equalsIgnoreCase("DamageSync")) aliases.add("DamageSync");
            if (path.contains("MineIgnore") || name.equalsIgnoreCase("MineIgnore")) aliases.add("MineIgnore");
            if (path.contains("MinePlace") || name.equalsIgnoreCase("MinePlace")) aliases.add("MinePlace");
            if (path.contains("Fill") || name.equalsIgnoreCase("Fill")) aliases.add("Fill");
            if (path.contains("Outline") || name.equalsIgnoreCase("Outline")) aliases.add("Outline");
            if (path.contains("LineWidth") || name.equalsIgnoreCase("LineWidth")) aliases.add("LineWidth");
            if (path.contains("Slide") || name.equalsIgnoreCase("Slide")) aliases.add("Slide");
            if (path.contains("Damage") || name.equalsIgnoreCase("Damage")) aliases.add("Damage");
        } else if ("KillAura".equalsIgnoreCase(canon)) {
            if (path.contains("Weapon") || name.equalsIgnoreCase("Weapon")) aliases.add("Weapon");
            if (path.contains("Swap") || name.equalsIgnoreCase("Swap")) aliases.add("Swap");
            if (path.contains("Mace") || name.equalsIgnoreCase("Mace")) aliases.add("Mace");
            if (path.contains("PauseEating") || name.equalsIgnoreCase("PauseEating")) aliases.add("PauseEating");
            if (path.contains("ShieldBreaker") || name.equalsIgnoreCase("ShieldBreaker")) aliases.add("ShieldBreaker");
            if (path.contains("Players") || name.equalsIgnoreCase("Players")) aliases.add("Players");
            if (path.contains("IgnoreNakeds") || name.equalsIgnoreCase("IgnoreNakeds")) aliases.add("IgnoreNakeds");
            if (path.contains("Animals") || name.equalsIgnoreCase("Animals")) aliases.add("Animals");
            if (path.contains("Hostiles") || name.equalsIgnoreCase("Hostiles")) aliases.add("Hostiles");
            if (path.contains("Neutrals") || name.equalsIgnoreCase("Neutrals")) aliases.add("Neutrals");
            if (path.contains("Crystals") || name.equalsIgnoreCase("Crystals")) aliases.add("Crystals");
            if (path.contains("Projectiles") || name.equalsIgnoreCase("Projectiles")) aliases.add("Projectiles");
            if (path.contains("IgnoreNamed") || name.equalsIgnoreCase("IgnoreNamed")) aliases.add("IgnoreNamed");
            if (path.contains("Fill") || name.equalsIgnoreCase("Fill")) aliases.add("Fill");
            if (path.contains("Outline") || name.equalsIgnoreCase("Outline")) aliases.add("Outline");
            if (path.contains("LineWidth") || name.equalsIgnoreCase("LineWidth")) aliases.add("LineWidth");
        } else if ("Speedmine".equalsIgnoreCase(canon)) {
            if (name.equalsIgnoreCase("Speed")) aliases.add("Damage");
            if (name.equalsIgnoreCase("Swap")) aliases.add("AutoSwap");
            if (path.contains("Fill") || name.equalsIgnoreCase("Fill")) aliases.add("Fill");
            if (path.contains("Outline") || name.equalsIgnoreCase("Outline")) aliases.add("Outline");
            if (path.contains("LineWidth") || name.equalsIgnoreCase("LineWidth")) aliases.add("LineWidth");
        } else if ("HoleESP".equalsIgnoreCase(canon)) {
            if (name.equalsIgnoreCase("BedrockFill")) aliases.add("SafeFill");
            if (name.equalsIgnoreCase("BedrockOutline")) aliases.add("SafeOutline");
            if (name.equalsIgnoreCase("ObsidianFill")) aliases.add("UnsafeFill");
            if (name.equalsIgnoreCase("ObsidianOutline")) aliases.add("UnsafeOutline");
            if (name.equalsIgnoreCase("CoveredFill")) aliases.add("TrappedFill");
            if (name.equalsIgnoreCase("CoveredOutline")) aliases.add("TrappedOutline");
            if (name.equalsIgnoreCase("Range")) aliases.add("Radius");
            if (name.equalsIgnoreCase("FillHeight")) aliases.add("Height");
        }

        return aliases;
    }
}
