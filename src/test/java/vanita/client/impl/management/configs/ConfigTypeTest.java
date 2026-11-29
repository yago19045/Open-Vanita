package vanita.client.impl.management.configs;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module.Category;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.setting.settings.BindSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.NumberSetting;

import java.awt.Color;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigTypeTest {

    private final Setting<?> color = new ColorSetting("Color", "", new Color(1, 2, 3));
    private final Setting<?> range = new NumberSetting("Range", "", 1, 6, 3, 0.1);
    private final Setting<?> bind = new BindSetting("Bind", "", -1);

    @Test
    void allKeepsEverything() {
        assertTrue(ConfigType.ALL.keepsEnabled(Category.COMBAT, "X"));
        assertTrue(ConfigType.ALL.keeps(Category.COMBAT, "X", color, false));
        assertTrue(ConfigType.ALL.keeps(Category.COMBAT, "X", range, false));
        assertTrue(ConfigType.ALL.keeps(Category.COMBAT, "X", bind, true));
    }

    @Test
    void modulesDropsColoursAndTheModuleBind() {
        assertTrue(ConfigType.MODULES.keepsEnabled(Category.RENDER, "X"));
        assertTrue(ConfigType.MODULES.keeps(Category.COMBAT, "X", range, false));
        assertFalse(ConfigType.MODULES.keeps(Category.COMBAT, "X", color, false));
        assertFalse(ConfigType.MODULES.keeps(Category.COMBAT, "X", bind, true));
        // a bind setting of the module's own (not its toggle bind) is a normal setting
        assertTrue(ConfigType.MODULES.keeps(Category.COMBAT, "X", bind, false));
    }

    @Test
    void visualsKeepsVisualModulesWholeAndOnlyColoursElsewhere() {
        assertTrue(ConfigType.VISUALS.keepsEnabled(Category.RENDER, "X"));
        assertTrue(ConfigType.VISUALS.keepsEnabled(Category.HUD, "X"));
        assertFalse(ConfigType.VISUALS.keepsEnabled(Category.CLIENT, "AntiCheat"));
        assertFalse(ConfigType.VISUALS.keeps(Category.CLIENT, "AntiCheat", range, false));
        assertTrue(ConfigType.VISUALS.keepsEnabled(Category.CLIENT, "GUI"));
        assertTrue(ConfigType.VISUALS.keeps(Category.CLIENT, "GUI", range, false));
        assertTrue(ConfigType.VISUALS.keeps(Category.COMBAT, "X", new NumberSetting("LineWidth", "", 1, 6, 3, 0.1), false));
        assertFalse(ConfigType.VISUALS.keepsEnabled(Category.COMBAT, "X"));
        assertTrue(ConfigType.VISUALS.keeps(Category.RENDER, "X", range, false));
        assertFalse(ConfigType.VISUALS.keeps(Category.RENDER, "X", bind, true));
        assertTrue(ConfigType.VISUALS.keeps(Category.COMBAT, "X", color, false));
        assertFalse(ConfigType.VISUALS.keeps(Category.COMBAT, "X", range, false));
    }

    @Test
    void colorsAndBindsKeepOnlyTheirOwn() {
        assertFalse(ConfigType.COLORS.keepsEnabled(Category.RENDER, "X"));
        assertTrue(ConfigType.COLORS.keeps(Category.COMBAT, "X", color, false));
        assertFalse(ConfigType.COLORS.keeps(Category.COMBAT, "X", range, false));
        assertFalse(ConfigType.BINDS.keepsEnabled(Category.COMBAT, "X"));
        assertTrue(ConfigType.BINDS.keeps(Category.COMBAT, "X", bind, true));
        assertFalse(ConfigType.BINDS.keeps(Category.COMBAT, "X", bind, false));
        assertFalse(ConfigType.BINDS.keeps(Category.COMBAT, "X", color, false));
    }

    @Test
    void foldersAndNames() {
        assertEquals("visuals", ConfigType.VISUALS.folder());
        assertEquals("Visuals", ConfigType.VISUALS.label());
        assertEquals(ConfigType.COLORS, ConfigType.byName("colors"));
        assertEquals(ConfigType.ALL, ConfigType.byName("ALL"));
        assertNull(ConfigType.byName("macro"));
    }
}
