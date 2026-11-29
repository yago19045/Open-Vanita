package vanita.client.impl.management.configs;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vanita.client.impl.modules.Module.Category;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigSummaryTest {

    private static final Map<String, Category> CATEGORIES = Map.of(
            "KillAura", Category.COMBAT, "AutoCrystal", Category.COMBAT, "Velocity", Category.MOVEMENT,
            "NoSlow", Category.MOVEMENT, "Speed", Category.MOVEMENT, "Themes", Category.CLIENT, "GUI", Category.CLIENT);

    private static JsonObject json(String s) {
        return JsonParser.parseString(s).getAsJsonObject();
    }

    private final JsonObject config = json("""
            {
              "KillAura": {"enabled": true, "settings": {"Range": 4.2, "Bind": 82}},
              "AutoCrystal": {"enabled": true, "settings": {"Grim": true, "Place/PlaceRange": 4.5, "Break/BreakRange": 4.0}},
              "Velocity": {"enabled": true, "settings": {"Mode": "GrimV2"}},
              "NoSlow": {"enabled": false, "settings": {"Strict": true, "Strict/Mode": "NCP"}},
              "Speed": {"enabled": false, "settings": {"Mode": "Grim"}},
              "Themes": {"enabled": true, "settings": {"Theme": "LiquidGlass", "Accent": {"rgba": -16711936, "rainbow": false}}},
              "GUI": {"settings": {"Theme": {"rgba": -6059777}}}
            }
            """);

    @Test
    void countsWhatIsOnAndWhichCategoryLeads() {
        ConfigSummary s = ConfigSummary.of(config, CATEGORIES);
        assertTrue(s.valid());
        assertEquals(7, s.modules());
        assertEquals(4, s.enabled());
        assertEquals(Category.COMBAT, s.dominant());
        assertEquals(50, s.dominantPercent());
    }

    @Test
    void anticheatComesFromTheModesOfModulesThatAreOn() {
        ConfigSummary s = ConfigSummary.of(config, CATEGORIES);
        assertEquals(List.of(new ConfigSummary.Count("Grim", 2)), s.anticheats());
    }

    @Test
    void highlightsAndThemeColours() {
        ConfigSummary s = ConfigSummary.of(config, CATEGORIES);
        assertEquals(new ConfigSummary.Line("KillAura Range", "4.2"), s.highlights().get(0));
        assertTrue(s.highlights().contains(new ConfigSummary.Line("AC Grim", "on")));
        assertTrue(s.highlights().contains(new ConfigSummary.Line("Velocity", "GrimV2")));
        assertTrue(s.highlights().contains(new ConfigSummary.Line("NoSlow", "NCP")));
        // The old Themes module is gone: its block is just an unknown module, not a highlight.
        assertFalse(s.highlights().stream().anyMatch(l -> l.label().equals("Theme")));
        assertFalse(s.highlights().stream().anyMatch(l -> l.label().equals("Criticals")));
        assertEquals(-6059777, s.guiTheme());
    }

    @Test
    void everyModuleWithItsSettings() {
        ConfigSummary s = ConfigSummary.of(config, CATEGORIES);
        ConfigSummary.ModuleInfo aura = s.details().stream().filter(m -> m.name().equals("KillAura")).findFirst().orElseThrow();
        assertEquals(true, aura.enabled());
        assertEquals(List.of(new ConfigSummary.Line("Range", "4.2"), new ConfigSummary.Line("Bind", "82")), aura.settings());
        ConfigSummary.ModuleInfo gui = s.details().stream().filter(m -> m.name().equals("GUI")).findFirst().orElseThrow();
        assertNull(gui.enabled());
        assertEquals("#A388FF", ConfigSummary.format(json("{\"c\":{\"rgba\":-6059777}}").get("c")));
    }

    @Test
    void nothingOnHasNoLeader() {
        ConfigSummary s = ConfigSummary.of(json("{\"KillAura\": {\"enabled\": false}}"), CATEGORIES);
        assertEquals(0, s.enabled());
        assertNull(s.dominant());
        assertTrue(s.anticheats().isEmpty());
    }

    @Test
    void anUnreadableFileIsInvalid(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("broken.json");
        Files.writeString(file, "{ not json");
        assertFalse(ConfigSummary.read(file, CATEGORIES).valid());
        assertFalse(ConfigSummary.read(dir.resolve("missing.json"), CATEGORIES).valid());
    }

    @Test
    void anticheatsGoFromMostToLeast() {
        ConfigSummary s = ConfigSummary.of(json("""
                {
                  "NoSlow": {"enabled": true, "settings": {"Strict": true, "Strict/Mode": "NCP"}},
                  "Velocity": {"enabled": true, "settings": {"Mode": "Grim"}},
                  "Speed": {"enabled": true, "settings": {"Mode": "GrimV2"}}
                }
                """), CATEGORIES);
        assertEquals(List.of(new ConfigSummary.Count("Grim", 2), new ConfigSummary.Count("NCP", 1)), s.anticheats());
    }

    @Test
    void aModuleWithoutOnOffCountsAndModesMatchByName() {
        assertEquals(List.of(new ConfigSummary.Count("NCP", 1)),
                ConfigSummary.of(json("{\"NoSlow\": {\"settings\": {\"Strict/Mode\": \"NCP\"}}}"), CATEGORIES).anticheats());
        assertEquals(List.of(new ConfigSummary.Count("Strict", 1)),
                ConfigSummary.of(json("{\"Speed\": {\"enabled\": true, \"settings\": {\"Mode\": \"StrafeStrict\"}}}"), CATEGORIES).anticheats());
    }

    @Test
    void anUnfoldedGroupIsNotAnAnticheatToggle() {
        ConfigSummary s = ConfigSummary.of(json("""
                {
                  "NoSlow": {"enabled": true, "settings": {"Strict": true, "Strict/Mode": "Grim", "Strict/MultiTask": true}},
                  "AutoCrystal": {"enabled": true, "settings": {"Strict": true}}
                }
                """), CATEGORIES);
        assertEquals(List.of(new ConfigSummary.Count("Grim", 1), new ConfigSummary.Count("Strict", 1)), s.anticheats());
    }
}
