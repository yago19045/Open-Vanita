package vanita.client.impl.management.configs;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;

import static org.junit.jupiter.api.Assertions.*;

class ConfigAliasesTest {

    @Test
    void resolvesCanonicalModuleNames() {
        assertEquals("Surround", ConfigAliases.canonicalModuleName("FeetPlace"));
        assertEquals("KillAura", ConfigAliases.canonicalModuleName("Aura"));
        assertEquals("Speedmine", ConfigAliases.canonicalModuleName("SpeedMine"));
        assertEquals("BlockHighlight", ConfigAliases.canonicalModuleName("BreakHighlight"));
        assertEquals("Freelook", ConfigAliases.canonicalModuleName("FreeLook"));
        assertEquals("FastUse", ConfigAliases.canonicalModuleName("FastPlace"));
        assertEquals("MainHand", ConfigAliases.canonicalModuleName("Mainhand"));
        assertEquals("Arrows", ConfigAliases.canonicalModuleName("BowAim"));
        assertEquals("Nametags", ConfigAliases.canonicalModuleName("NameTags"));
        assertEquals("GUI", ConfigAliases.canonicalModuleName("UI"));
        assertEquals("Font", ConfigAliases.canonicalModuleName("Fonts"));
        assertEquals("Notification", ConfigAliases.canonicalModuleName("Notifications"));
        assertEquals("AntiVoid", ConfigAliases.canonicalModuleName("Avoid"));
        assertEquals("PistonCrystal", ConfigAliases.canonicalModuleName("PistonCrystal"));
        assertEquals("AutoCraft", ConfigAliases.canonicalModuleName("AutoUpgrade"));
    }

    @Test
    void findsModuleObjectsWithAliasesAndCaseInsensitivity() {
        JsonObject root = JsonParser.parseString("""
                {
                    "FeetPlace": {"enabled": true},
                    "aura": {"enabled": false},
                    "speedmine": {"enabled": true}
                }
                """).getAsJsonObject();

        assertNotNull(ConfigAliases.findModuleObject(root, "Surround"));
        assertTrue(ConfigAliases.findModuleObject(root, "Surround").get("enabled").getAsBoolean());

        assertNotNull(ConfigAliases.findModuleObject(root, "KillAura"));
        assertFalse(ConfigAliases.findModuleObject(root, "KillAura").get("enabled").getAsBoolean());

        assertNotNull(ConfigAliases.findModuleObject(root, "Speedmine"));
        assertTrue(ConfigAliases.findModuleObject(root, "Speedmine").get("enabled").getAsBoolean());
    }

    @Test
    void findsSettingsAcrossPathVariationsAndAliases() {
        JsonObject crystalSettings = JsonParser.parseString("""
                {
                    "PlaceRange": 4.5,
                    "BreakDelay": 2,
                    "Damage": 1.2
                }
                """).getAsJsonObject();

        NumberSetting placeRange = new NumberSetting("PlaceRange", "", 1, 6, 3, 0.1);
        placeRange.in(new vanita.client.impl.setting.settings.GroupSetting("Place", ""));

        assertEquals("Place/PlaceRange", placeRange.getPath());
        assertNotNull(ConfigAliases.findSetting(crystalSettings, placeRange, "AutoCrystal"));
        assertEquals(4.5, ConfigAliases.findSetting(crystalSettings, placeRange, "AutoCrystal").getAsDouble());

        NumberSetting breakDelay = new NumberSetting("BreakDelay", "", 0, 10, 0);
        breakDelay.in(new vanita.client.impl.setting.settings.GroupSetting("Grim", ""));
        assertEquals("Grim/BreakDelay", breakDelay.getPath());
        assertNotNull(ConfigAliases.findSetting(crystalSettings, breakDelay, "AutoCrystal"));
        assertEquals(2, ConfigAliases.findSetting(crystalSettings, breakDelay, "AutoCrystal").getAsInt());
    }

    @Test
    void adaptsSpecialSettingValues() {
        BooleanSetting instant = new BooleanSetting("Instant", "", false);
        assertEquals(new JsonPrimitive(true), ConfigAliases.adaptSettingValue(instant, new JsonPrimitive("instant")));
        assertEquals(new JsonPrimitive(false), ConfigAliases.adaptSettingValue(instant, new JsonPrimitive("off")));
    }

    @Test
    void summaryRecognizesAliasedModules() {
        JsonObject root = JsonParser.parseString("""
                {
                    "client": "zio",
                    "category": "all",
                    "Aura": {"enabled": true, "settings": {"Range": 4.5}},
                    "FeetPlace": {"enabled": true, "settings": {"Jump": true}},
                    "SpeedMine": {"enabled": false, "settings": {"Damage": 0.8}},
                    "ESP": {"enabled": true}
                }
                """).getAsJsonObject();

        java.util.Map<String, vanita.client.impl.modules.Module.Category> categories = java.util.Map.of(
                "KillAura", vanita.client.impl.modules.Module.Category.COMBAT,
                "Surround", vanita.client.impl.modules.Module.Category.COMBAT,
                "Speedmine", vanita.client.impl.modules.Module.Category.PLAYER,
                "ESP", vanita.client.impl.modules.Module.Category.RENDER
        );

        ConfigSummary summary = ConfigSummary.of(root, categories);
        assertTrue(summary.valid());
        assertEquals(4, summary.modules());
        assertEquals(3, summary.enabled());
        assertEquals(vanita.client.impl.modules.Module.Category.COMBAT, summary.dominant());
        assertEquals(67, summary.dominantPercent());
    }
}

