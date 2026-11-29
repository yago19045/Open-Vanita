package vanita.client.impl.management.configs;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import vanita.client.impl.management.Manager;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.log.Log;
import net.minecraft.ChatFormatting;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

/**
 * Importer for Mio and Zio presets/configs.
 * Automatically discovers preset files from local instances and known directories,
 * translates module and setting names to Vanita conventions, normalizes color formats,
 * saves to Vanita configs, and activates the preset immediately.
 */
public final class MioConfigImporter {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final Map<String, String> MODULE_MAP = new HashMap<>();

    static {
        // Module name mappings from Mio/Zio to Vanita
        MODULE_MAP.put("FeetPlace", "Surround");
        MODULE_MAP.put("Aura", "KillAura");
        MODULE_MAP.put("SpeedMine", "Speedmine");
        MODULE_MAP.put("BreakHighlight", "BlockHighlight");
        MODULE_MAP.put("FreeLook", "Freelook");
        MODULE_MAP.put("FastPlace", "FastUse");
        MODULE_MAP.put("Mainhand", "MainHand");
        MODULE_MAP.put("BowAim", "Arrows");
        MODULE_MAP.put("NameTags", "Nametags");
        MODULE_MAP.put("UI", "GUI");
        MODULE_MAP.put("Fonts", "Font");
        MODULE_MAP.put("Notifications", "Notification");
        MODULE_MAP.put("Avoid", "AntiVoid");
        MODULE_MAP.put("AutoUpgrade", "AutoCraft");
    }

    private MioConfigImporter() {}

    /**
     * Finds potential root directories where Mio or Zio presets might be stored.
     */
    public static List<Path> getMioPresetRoots() {
        Set<Path> roots = new LinkedHashSet<>();
        Minecraft mc = Minecraft.getInstance();

        // 1. Current Minecraft game directory
        if (mc != null && mc.gameDirectory != null) {
            Path gamePath = mc.gameDirectory.toPath();
            roots.add(gamePath.resolve("mio-fabric").resolve("presets"));
            roots.add(gamePath.resolve("zio").resolve("presets"));
            roots.add(gamePath.resolve("vanita").resolve("imports").resolve("mio"));
            roots.add(gamePath.resolve("vanita").resolve("imports"));

            Path parent = gamePath.getParent();
            if (parent != null) {
                roots.add(parent.resolve("mio-fabric").resolve("presets"));
                roots.add(parent.resolve("zio").resolve("presets"));
            }
        }

        // 2. User AppData (Windows)
        String appdata = System.getenv("APPDATA");
        if (appdata != null) {
            Path appdataPath = Paths.get(appdata);

            // Specific known Mio instance
            roots.add(appdataPath.resolve("PrismLauncher/instances/mio 1.21.11/minecraft/mio-fabric/presets"));

            // Scan all PrismLauncher instances
            Path prismInstances = appdataPath.resolve("PrismLauncher/instances");
            if (Files.isDirectory(prismInstances)) {
                try (DirectoryStream<Path> stream = Files.newDirectoryStream(prismInstances)) {
                    for (Path inst : stream) {
                        if (Files.isDirectory(inst)) {
                            roots.add(inst.resolve("minecraft/mio-fabric/presets"));
                            roots.add(inst.resolve(".minecraft/mio-fabric/presets"));
                            roots.add(inst.resolve("minecraft/zio/presets"));
                            roots.add(inst.resolve(".minecraft/zio/presets"));
                        }
                    }
                } catch (IOException ignored) {}
            }

            // Standard .minecraft
            roots.add(appdataPath.resolve(".minecraft/mio-fabric/presets"));
            roots.add(appdataPath.resolve(".minecraft/zio/presets"));
        }

        // 3. User Home (Linux / macOS / Fallback)
        String userHome = System.getProperty("user.home");
        if (userHome != null) {
            Path homePath = Paths.get(userHome);
            roots.add(homePath.resolve(".minecraft/mio-fabric/presets"));
            roots.add(homePath.resolve(".minecraft/zio/presets"));
            roots.add(homePath.resolve(".local/share/PrismLauncher/instances"));
        }

        List<Path> validRoots = new ArrayList<>();
        for (Path root : roots) {
            if (Files.isDirectory(root)) {
                validRoots.add(root);
            }
        }
        return validRoots;
    }

    /**
     * Lists preset names available to import for tab-completion.
     */
    public static List<String> listAvailablePresets() {
        Set<String> presetNames = new LinkedHashSet<>();
        List<Path> roots = getMioPresetRoots();

        for (Path root : roots) {
            try {
                // Top-level files in presets directory
                try (DirectoryStream<Path> stream = Files.newDirectoryStream(root, "*.json")) {
                    for (Path file : stream) {
                        String name = ConfigFiles.baseName(file);
                        presetNames.add(name);
                    }
                }

                // Subfolders like all, modules, visuals, colors, binds
                for (String sub : List.of("all", "modules", "visuals", "colors", "binds", "hud")) {
                    Path subDir = root.resolve(sub);
                    if (Files.isDirectory(subDir)) {
                        try (DirectoryStream<Path> stream = Files.newDirectoryStream(subDir, "*.json")) {
                            for (Path file : stream) {
                                String name = ConfigFiles.baseName(file);
                                presetNames.add(name);
                                presetNames.add(sub + "/" + name);
                            }
                        }
                    }
                }
            } catch (IOException ignored) {}
        }

        List<String> sorted = new ArrayList<>(presetNames);
        Collections.sort(sorted, String.CASE_INSENSITIVE_ORDER);
        return sorted;
    }

    /**
     * Resolves a preset query (name or file path) to an actual Path.
     */
    public static Path resolvePresetFile(String query) {
        if (query == null || query.isBlank()) return null;

        // Direct path
        Path direct = Paths.get(query);
        if (Files.isRegularFile(direct)) return direct;
        if (!query.endsWith(".json")) {
            Path directJson = Paths.get(query + ".json");
            if (Files.isRegularFile(directJson)) return directJson;
        }

        List<Path> roots = getMioPresetRoots();
        String jsonName = query.endsWith(".json") ? query : query + ".json";

        for (Path root : roots) {
            // Check exact relative path
            Path candidate = root.resolve(jsonName);
            if (Files.isRegularFile(candidate)) return candidate;

            // Check without folder prefix if provided
            if (!query.contains("/") && !query.contains("\\")) {
                for (String sub : List.of("all", "modules", "visuals", "colors", "binds")) {
                    Path subCandidate = root.resolve(sub).resolve(jsonName);
                    if (Files.isRegularFile(subCandidate)) return subCandidate;
                }
            }
        }

        return null;
    }

    /**
     * Imports a Mio/Zio preset and applies it.
     */
    public static boolean importPreset(String presetQuery, String customDestName) {
        Path sourcePath = resolvePresetFile(presetQuery);
        if (sourcePath == null) {
            ChatUtil.sendError("Preset not found: " + presetQuery);
            return false;
        }

        JsonObject root;
        try (Reader reader = Files.newBufferedReader(sourcePath, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) {
                ChatUtil.sendError("Invalid preset format in: " + sourcePath.getFileName());
                return false;
            }
            root = parsed.getAsJsonObject();
        } catch (Exception e) {
            Log.error("Failed to read Mio preset: {}", sourcePath, e);
            ChatUtil.sendError("Failed to read preset: " + e.getMessage());
            return false;
        }

        // Determine ConfigType
        ConfigType targetType = ConfigType.ALL;
        if (root.has("category")) {
            String cat = root.get("category").getAsString();
            ConfigType match = ConfigType.byName(cat);
            if (match != null) targetType = match;
        } else {
            String pathStr = sourcePath.toString().toLowerCase(Locale.ROOT);
            if (pathStr.contains("visuals")) targetType = ConfigType.VISUALS;
            else if (pathStr.contains("modules")) targetType = ConfigType.MODULES;
            else if (pathStr.contains("colors")) targetType = ConfigType.COLORS;
            else if (pathStr.contains("binds")) targetType = ConfigType.BINDS;
        }

        // Determine destination name
        String rawName = (customDestName != null && !customDestName.isBlank()) 
                ? customDestName.trim() 
                : ConfigFiles.baseName(sourcePath);
        
        // Sanitize name for filename
        String destName = rawName.replaceAll("[/\\\\:*?\"<>|]", "_");
        if (!ConfigFiles.validName(destName)) {
            destName = "imported_" + System.currentTimeMillis();
        }

        JsonObject vanitaRoot = new JsonObject();
        int importedModules = 0;

        for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
            String modName = entry.getKey();
            if (modName.equalsIgnoreCase("client") || modName.equalsIgnoreCase("category")) continue;
            if (!entry.getValue().isJsonObject()) continue;

            String targetModName = MODULE_MAP.getOrDefault(modName, modName);
            JsonObject mioMod = entry.getValue().getAsJsonObject();
            JsonObject vanitaMod = new JsonObject();

            if (mioMod.has("enabled")) {
                vanitaMod.add("enabled", mioMod.get("enabled"));
            }

            JsonObject vanitaSettings = new JsonObject();

            // Port keybind, bind mode, drawn
            if (mioMod.has("key")) {
                vanitaSettings.add("Bind", mioMod.get("key"));
            }
            if (mioMod.has("state")) {
                String state = mioMod.get("state").getAsString();
                String mode = "Toggle";
                if ("hold".equalsIgnoreCase(state)) mode = "Hold";
                else if ("reverse".equalsIgnoreCase(state)) mode = "Reverse";
                vanitaSettings.addProperty("Bind Mode", mode);
            }
            if (mioMod.has("drawn")) {
                vanitaSettings.add("Drawn", mioMod.get("drawn"));
            }

            // Port and convert settings
            if (mioMod.has("settings") && mioMod.get("settings").isJsonObject()) {
                JsonObject mioSettings = mioMod.getAsJsonObject("settings");
                for (Map.Entry<String, JsonElement> sEntry : mioSettings.entrySet()) {
                    String sKey = sEntry.getKey();
                    JsonElement sVal = convertColors(sEntry.getValue());

                    // Module-specific adaptations
                    mapSetting(targetModName, sKey, sVal, vanitaSettings);
                }
            }

            if (vanitaSettings.size() > 0) {
                vanitaMod.add("settings", vanitaSettings);
            }

            vanitaRoot.add(targetModName, vanitaMod);
            importedModules++;
        }

        // Save into Vanita configs
        try {
            Path destFile = Manager.CONFIG.files().file(targetType, destName);
            Files.createDirectories(destFile.getParent());
            try (Writer writer = Files.newBufferedWriter(destFile, StandardCharsets.UTF_8)) {
                GSON.toJson(vanitaRoot, writer);
            }
            Log.info("Mio preset '{}' successfully converted and saved as {}/{}", presetQuery, targetType.folder(), destName);
        } catch (IOException e) {
            Log.error("Failed to write converted config", e);
            ChatUtil.sendError("Failed to save imported config: " + e.getMessage());
            return false;
        }

        // Load into active client state
        boolean loaded = Manager.CONFIG.load(targetType, destName);
        if (loaded) {
            ChatUtil.sendInfo(ChatFormatting.GREEN + "Imported " + ChatFormatting.AQUA + "Mio" 
                    + ChatFormatting.GREEN + " preset " + ChatFormatting.WHITE + presetQuery 
                    + ChatFormatting.GREEN + " as " + ChatFormatting.YELLOW + destName 
                    + ChatFormatting.GREEN + " (" + importedModules + " modules) and applied!");
            return true;
        } else {
            ChatUtil.sendError("Config saved to " + destName + " but could not be loaded into memory.");
            return false;
        }
    }

    private static void mapSetting(String module, String key, JsonElement val, JsonObject target) {
        // Surround / FeetPlace mappings
        if ("Surround".equalsIgnoreCase(module)) {
            switch (key) {
                case "Jump" -> { target.add("AutoDisable/Jump", val); return; }
                case "Chorus" -> { target.add("AutoDisable/Chorus", val); return; }
                case "Pearl" -> { target.add("AutoDisable/Pearl", val); return; }
                case "RubberBand" -> { target.add("AutoDisable/RubberBand", val); return; }
                case "Height" -> { target.add("AutoDisable/Height", val); return; }
                case "Sequential" -> {
                    if (val.isJsonPrimitive() && val.getAsJsonPrimitive().isBoolean()) {
                        target.addProperty("Sequential", val.getAsBoolean() ? "Strong" : "None");
                        return;
                    }
                }
                case "Fill" -> { target.add("Render/Fill", val); return; }
                case "Outline" -> { target.add("Render/Outline", val); return; }
                case "LineWidth" -> { target.add("Render/LineWidth", val); return; }
                case "Fade" -> { target.add("Render/Fade", val); return; }
                case "FadeTime" -> { target.add("Render/FadeTime", val); return; }
            }
        }

        // AutoCrystal mappings
        if ("AutoCrystal".equalsIgnoreCase(module)) {
            switch (key) {
                case "PlaceRange" -> { target.add("Place/PlaceRange", val); return; }
                case "PlaceWallRange" -> { target.add("Place/PlaceWallRange", val); return; }
                case "PlaceDelay" -> { target.add("Grim/PlaceDelay", val); return; }
                case "BreakRange" -> { target.add("Break/BreakRange", val); return; }
                case "BreakWallRange" -> { target.add("Break/BreakWallRange", val); return; }
                case "BreakDelay" -> { target.add("Grim/BreakDelay", val); return; }
                case "Instant" -> {
                    if (val.isJsonPrimitive() && val.getAsJsonPrimitive().isString()) {
                        target.addProperty("Break/Instant", !val.getAsString().equalsIgnoreCase("off"));
                        return;
                    } else if (val.isJsonPrimitive() && val.getAsJsonPrimitive().isBoolean()) {
                        target.add("Break/Instant", val);
                        return;
                    }
                }
                case "Inhibit" -> { target.add("Break/Inhibit", val); return; }
                case "MinDamage" -> { target.add("Damage/MinDamage", val); return; }
                case "MaxSelfPlace" -> { target.add("Damage/MaxSelf", val); return; }
                case "MaxSelfHit" -> { target.add("Damage/MaxSelfBreak", val); return; }
                case "DamageRatio" -> { target.add("Damage/DamageRatio", val); return; }
                case "MinBreakDamage" -> { target.add("Damage/MinBreakDamage", val); return; }
                case "MaxSelfBreak" -> { target.add("Damage/MaxSelfBreak", val); return; }
                case "AntiSuicide" -> { target.add("Damage/AntiSuicide", val); return; }
                case "CrystalRange" -> { target.add("Damage/CrystalRange", val); return; }
                case "Terrain" -> { target.add("Damage/Terrain", val); return; }
                case "FacePlace" -> { target.add("FacePlace", val); return; }
                case "FacePlaceHealth" -> { target.add("FacePlace/Health", val); return; }
                case "FacePlaceArmor" -> { target.add("FacePlace/ArmorThreshold", val); return; }
                case "DamageSync" -> { target.add("FacePlace/DamageSync", val); return; }
                case "MineIgnore" -> { target.add("Speedmine/MineIgnore", val); return; }
                case "MinePlace" -> { target.add("Speedmine/MinePlace", val); return; }
                case "Fill" -> { target.add("Render/Fill", val); return; }
                case "Outline" -> { target.add("Render/Outline", val); return; }
                case "LineWidth" -> { target.add("Render/LineWidth", val); return; }
                case "Slide" -> { target.add("Render/Slide", val); return; }
                case "Damage" -> { target.add("Render/Damage", val); return; }
            }
        }

        // KillAura / Aura mappings
        if ("KillAura".equalsIgnoreCase(module)) {
            switch (key) {
                case "Weapon" -> { target.add("Weapons/Weapon", val); return; }
                case "Swap" -> { target.add("Weapons/Swap", val); return; }
                case "Mace" -> { target.add("Weapons/Mace", val); return; }
                case "PauseEating" -> { target.add("Weapons/PauseEating", val); return; }
                case "ShieldBreaker" -> { target.add("Weapons/ShieldBreaker", val); return; }
                case "Players" -> { target.add("Targets/Players", val); return; }
                case "IgnoreNakeds" -> { target.add("Targets/IgnoreNakeds", val); return; }
                case "Animals" -> { target.add("Targets/Animals", val); return; }
                case "Hostiles" -> { target.add("Targets/Hostiles", val); return; }
                case "Neutrals" -> { target.add("Targets/Neutrals", val); return; }
                case "Crystals" -> { target.add("Targets/Crystals", val); return; }
                case "Projectiles" -> { target.add("Targets/Projectiles", val); return; }
                case "IgnoreNamed" -> { target.add("Targets/IgnoreNamed", val); return; }
                case "Fill" -> { target.add("Render/Fill", val); return; }
                case "Outline" -> { target.add("Render/Outline", val); return; }
                case "LineWidth" -> { target.add("Render/LineWidth", val); return; }
            }
        }

        // HoleESP mappings
        if ("HoleESP".equalsIgnoreCase(module)) {
            switch (key) {
                case "SafeFill" -> { target.add("BedrockFill", val); return; }
                case "SafeOutline" -> { target.add("BedrockOutline", val); return; }
                case "UnsafeFill" -> { target.add("ObsidianFill", val); return; }
                case "UnsafeOutline" -> { target.add("ObsidianOutline", val); return; }
                case "TrappedFill" -> { target.add("CoveredFill", val); return; }
                case "TrappedOutline" -> { target.add("CoveredOutline", val); return; }
                case "Radius" -> { target.add("Range", val); return; }
                case "Height" -> { target.add("FillHeight", val); return; }
            }
        }

        // Speedmine mappings: the grouped settings live under their group's path; the page toggles have no setting.
        if ("Speedmine".equalsIgnoreCase(module)) {
            switch (key) {
                case "RebreakPage", "SwapPage" -> { return; }
                case "Rebreak" -> { target.add("Rebreak/Rebreak", val); return; }
                case "Async", "InstantDelay", "HoldingBest" -> { target.add("Rebreak/" + key, val); return; }
                case "AutoSwap", "SwapBack", "1.21", "Alternative", "SwapReset" -> { target.add("Swap/" + key, val); return; }
                case "SneakExtend" -> { target.add("ExtraBreak/SneakExtend", val); return; }
                case "Limit" -> { target.add("Rotate/Limit", val); return; }
                case "LineWidth", "RenderMode", "Air", "Fade", "ColorMode", "Fill", "Outline" -> { target.add("Render/" + key, val); return; }
            }
        }

        // Default: keep key and value
        target.add(key, val);
    }

    /**
     * Recursively transforms RGBA arrays into packed RGB integer values.
     */
    private static JsonElement convertColors(JsonElement el) {
        if (el == null) return null;
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            if (obj.has("rgba")) {
                JsonElement rgba = obj.get("rgba");
                if (rgba.isJsonArray()) {
                    JsonArray arr = rgba.getAsJsonArray();
                    int r = arr.size() > 0 ? arr.get(0).getAsInt() : 255;
                    int g = arr.size() > 1 ? arr.get(1).getAsInt() : 255;
                    int b = arr.size() > 2 ? arr.get(2).getAsInt() : 255;
                    int a = arr.size() > 3 ? arr.get(3).getAsInt() : 255;
                    int packed = (a << 24) | (r << 16) | (g << 8) | b;
                    JsonObject copy = obj.deepCopy();
                    copy.addProperty("rgba", packed);
                    return copy;
                }
            }
            JsonObject copy = new JsonObject();
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                copy.add(e.getKey(), convertColors(e.getValue()));
            }
            return copy;
        } else if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            // Check if this array itself looks like a color [r, g, b, a]
            if (arr.size() == 4 && isAllInts(arr)) {
                int r = arr.get(0).getAsInt();
                int g = arr.get(1).getAsInt();
                int b = arr.get(2).getAsInt();
                int a = arr.get(3).getAsInt();
                int packed = (a << 24) | (r << 16) | (g << 8) | b;
                JsonObject colorObj = new JsonObject();
                colorObj.addProperty("rgba", packed);
                colorObj.addProperty("rainbow", false);
                colorObj.addProperty("useAccent", false);
                colorObj.addProperty("sync", false);
                return colorObj;
            }
            JsonArray copy = new JsonArray();
            for (JsonElement item : arr) {
                copy.add(convertColors(item));
            }
            return copy;
        }
        return el;
    }

    private static boolean isAllInts(JsonArray arr) {
        for (JsonElement e : arr) {
            if (!e.isJsonPrimitive()) return false;
            try {
                int v = e.getAsInt();
                if (v < 0 || v > 255) return false;
            } catch (Exception ex) {
                return false;
            }
        }
        return true;
    }

    public static List<String> supportedClients() {
        return List.of("mio", "zio");
    }

    public static List<String> suggestPresets(String client) {
        if ("mio".equalsIgnoreCase(client) || "zio".equalsIgnoreCase(client)) {
            return listAvailablePresets();
        }
        return Collections.emptyList();
    }
}

