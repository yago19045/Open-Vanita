package vanita.client.impl.setting.settings;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import vanita.client.impl.color.AccentColor;
import vanita.client.impl.theme.ClientTheme;
import vanita.client.impl.theme.ClientThemeStore;
import vanita.client.impl.theme.Shade;

import java.awt.Color;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorSettingLockTest {
    private static final Color OWN = new Color(10, 20, 30, 40);

    @AfterEach
    void reset() {
        ClientThemeStore.use(ClientTheme.CUSTOM);
        AccentColor.setBase(new Color(167, 123, 234));
        AccentColor.setRainbow(false);
    }

    private static void lockTo(Color theme) {
        AccentColor.setBase(theme);
        ClientThemeStore.use(ClientTheme.LIQUID_GLASS);
    }

    @Test
    void customPassesThrough() {
        ColorSetting s = new ColorSetting("Fill", "", OWN);
        assertFalse(s.isLocked());
        assertEquals(OWN, s.get());
    }

    @Test
    void lockedTakesTheThemeColourAndItsOwnAlpha() {
        ColorSetting s = new ColorSetting("Fill", "", OWN);
        lockTo(new Color(255, 0, 0));
        assertTrue(s.isLocked());
        assertEquals(new Color(255, 0, 0, 40), s.get());
    }

    @Test
    void lockedWithoutAlphaIsOpaque() {
        ColorSetting s = new ColorSetting("Fill", "", OWN, false);
        lockTo(new Color(255, 0, 0));
        assertEquals(255, s.get().getAlpha());
    }

    @Test
    void lockedAppliesTheShade() {
        ColorSetting s = new ColorSetting("Fill", "", OWN).shade(Shade.COMPLEMENT);
        lockTo(new Color(255, 0, 0));
        assertEquals(new Color(0, 255, 255, 40), s.get());
    }

    @Test
    void lockBeatsRainbowAndSync() {
        ColorSetting s = new ColorSetting("Fill", "", OWN);
        s.setRainbow(true);
        lockTo(new Color(255, 0, 0));
        assertEquals(new Color(255, 0, 0, 40), s.get());
    }

    @Test
    void storedValueIsUntouched() {
        ColorSetting s = new ColorSetting("Fill", "", OWN);
        lockTo(new Color(255, 0, 0));
        s.get();
        assertEquals(OWN, s.getRaw());
        assertEquals(OWN.getRGB(), ((JsonObject) s.toJson()).get("rgba").getAsInt());
        ClientThemeStore.use(ClientTheme.CUSTOM);
        assertEquals(OWN, s.get());
    }

    @Test
    void shadeDefaultsToNoneAndNullIsNone() {
        ColorSetting s = new ColorSetting("Fill", "", OWN);
        assertEquals(Shade.NONE, s.getShade());
        assertEquals(Shade.NONE, s.shade(null).getShade());
    }
}
