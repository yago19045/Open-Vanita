package vanita.client.impl.setting;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;
import vanita.client.impl.setting.settings.BindSetting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.SetSetting;
import vanita.client.impl.setting.settings.StringSetting;
import vanita.client.impl.util.keyboard.Keybinding;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SettingTest {

    enum Mode { A, B }

    @Test
    void onChangeFiresOnceWhenValueChanges() {
        BooleanSetting setting = new BooleanSetting("B", "", false);
        List<Boolean> seen = new ArrayList<>();
        setting.onChange(seen::add);

        setting.set(true);
        setting.set(true);

        assertEquals(List.of(true), seen);
    }

    @Test
    void onChangeReturnsSameInstanceForChaining() {
        NumberSetting setting = new NumberSetting("N", "", 0, 10, 5);

        NumberSetting chained = setting.onChange(v -> {
        });

        assertSame(setting, chained);
    }

    @Test
    void numberSettingNotifiesClampedValue() {
        NumberSetting setting = new NumberSetting("N", "", 0, 10, 5);
        List<Number> seen = new ArrayList<>();
        setting.onChange(seen::add);

        setting.set(15);
        setting.set(12);

        assertEquals(List.of(10), seen);
        assertEquals(10, setting.getInt());
    }

    @Test
    void resetNotifiesOnlyWhenValueDiffers() {
        EnumSetting<Mode> setting = new EnumSetting<>("M", "", Mode.A);
        List<Mode> seen = new ArrayList<>();
        setting.onChange(seen::add);

        setting.reset();
        setting.set(Mode.B);
        setting.reset();

        assertEquals(List.of(Mode.B, Mode.A), seen);
    }

    @Test
    void setSettingNotifiesOnlyOnContentChange() {
        SetSetting<String> setting = new SetSetting<>("S", "", String.class);
        List<Set<String>> seen = new ArrayList<>();
        setting.onChange(v -> seen.add(Set.copyOf(v)));

        setting.add("a");
        setting.add("a");
        setting.remove("x");
        setting.toggle("b");
        setting.toggle("a");
        setting.clear();
        setting.clear();

        assertEquals(List.of(Set.of("a"), Set.of("a", "b"), Set.of("b"), Set.<String>of()), seen);
    }

    @Test
    void setSettingSetCopiesInput() {
        SetSetting<String> setting = new SetSetting<>("S", "", String.class);
        Set<String> input = new HashSet<>(Set.of("a"));

        setting.set(input);
        input.add("b");

        assertEquals(Set.of("a"), setting.get());
    }

    @Test
    void setSettingResetRestoresDefaultsAndNotifies() {
        SetSetting<String> setting = new SetSetting<>("S", "", String.class, Set.of("a"));
        List<Set<String>> seen = new ArrayList<>();
        setting.onChange(v -> seen.add(Set.copyOf(v)));

        setting.add("b");
        setting.reset();
        setting.add("c");

        assertEquals(Set.of("a", "c"), setting.get());
        assertEquals(List.of(Set.of("a", "b"), Set.of("a"), Set.of("a", "c")), seen);
    }

    @Test
    void setSettingFromJsonReplacesContentAndNotifiesOnce() {
        SetSetting<String> setting = new SetSetting<>("S", "", String.class, Set.of("a"));
        List<Set<String>> seen = new ArrayList<>();
        setting.onChange(v -> seen.add(Set.copyOf(v)));
        JsonArray json = new JsonArray();
        json.add("b");
        json.add("c");

        setting.fromJson(json);

        assertEquals(Set.of("b", "c"), setting.get());
        assertEquals(List.of(Set.of("b", "c")), seen);
    }

    @Test
    void colorFromJsonNotifies() {
        ColorSetting setting = new ColorSetting("C", "", new Color(255, 0, 0, 255));
        List<Color> seen = new ArrayList<>();
        setting.onChange(seen::add);

        setting.fromJson(new JsonPrimitive(new Color(0, 255, 0, 255).getRGB()));

        assertEquals(List.of(new Color(0, 255, 0, 255)), seen);
    }

    @Test
    void colorResetClearsRainbowBeforeNotifying() {
        ColorSetting setting = new ColorSetting("C", "", new Color(255, 0, 0, 255));
        setting.set(new Color(0, 255, 0, 255));
        setting.setRainbow(true);
        List<Boolean> rainbowSeen = new ArrayList<>();
        List<Color> seen = new ArrayList<>();
        setting.onChange(v -> {
            rainbowSeen.add(setting.isRainbow());
            seen.add(v);
        });

        setting.reset();

        assertEquals(List.of(false), rainbowSeen);
        assertEquals(List.of(new Color(255, 0, 0, 255)), seen);
    }

    @Test
    void colorFromJsonAppliesRainbowBeforeNotifying() {
        ColorSetting setting = new ColorSetting("C", "", new Color(255, 0, 0, 255));
        List<Boolean> rainbowSeen = new ArrayList<>();
        setting.onChange(v -> rainbowSeen.add(setting.isRainbow()));
        JsonObject json = new JsonObject();
        json.addProperty("rgba", new Color(0, 255, 0, 255).getRGB());
        json.addProperty("rainbow", true);

        setting.fromJson(json);

        assertEquals(List.of(true), rainbowSeen);
        assertEquals(new Color(0, 255, 0, 255), setting.getRaw());
    }

    @Test
    void onChangeRejectsNullListener() {
        BooleanSetting setting = new BooleanSetting("B", "", false);

        assertThrows(NullPointerException.class, () -> setting.onChange(null));
    }

    @Test
    void bindSettingSetKeyNotifies() {
        BindSetting setting = new BindSetting("Bind", "", -1);
        List<Keybinding> seen = new ArrayList<>();
        setting.onChange(seen::add);

        setting.setKey(65);
        setting.setKey(65);

        assertEquals(List.of(Keybinding.ofKey(65)), seen);
        assertEquals(65, setting.getKey());
    }

    @Test
    void throwingListenerDoesNotBlockOthersOrTheValue() {
        StringSetting setting = new StringSetting("S", "", "x");
        List<String> seen = new ArrayList<>();
        setting.onChange(v -> {
            throw new IllegalStateException("boom");
        });
        setting.onChange(seen::add);

        setting.set("y");

        assertEquals("y", setting.get());
        assertEquals(List.of("y"), seen);
    }

    @Test
    void colorSettingUsesAccentColorWhenToggleIsOn() {
        vanita.client.impl.color.AccentColor.setBase(new java.awt.Color(10, 20, 30, 255));
        vanita.client.impl.color.AccentColor.setRainbow(false);

        vanita.client.impl.setting.settings.ColorSetting s =
                new vanita.client.impl.setting.settings.ColorSetting("c", "d", new java.awt.Color(200, 100, 50, 128));
        s.setUseAccent(true);

        java.awt.Color c = s.get();
        org.junit.jupiter.api.Assertions.assertEquals(10, c.getRed());
        org.junit.jupiter.api.Assertions.assertEquals(20, c.getGreen());
        org.junit.jupiter.api.Assertions.assertEquals(30, c.getBlue());
        // Alpha herda do valor local:
        org.junit.jupiter.api.Assertions.assertEquals(128, c.getAlpha());
    }

    @Test
    void colorSettingReturnsRawValueWhenUseAccentIsOff() {
        vanita.client.impl.setting.settings.ColorSetting s =
                new vanita.client.impl.setting.settings.ColorSetting("c", "d", new java.awt.Color(200, 100, 50, 128));
        s.setUseAccent(false);

        java.awt.Color c = s.get();
        org.junit.jupiter.api.Assertions.assertEquals(200, c.getRed());
        org.junit.jupiter.api.Assertions.assertEquals(100, c.getGreen());
        org.junit.jupiter.api.Assertions.assertEquals(50, c.getBlue());
    }

    @Test
    void colorSettingRoundTripsUseAccentThroughJson() {
        vanita.client.impl.setting.settings.ColorSetting s =
                new vanita.client.impl.setting.settings.ColorSetting("c", "d", new java.awt.Color(200, 100, 50, 128));
        s.setUseAccent(true);
        com.google.gson.JsonElement json = s.toJson();

        vanita.client.impl.setting.settings.ColorSetting s2 =
                new vanita.client.impl.setting.settings.ColorSetting("c", "d", new java.awt.Color(1, 2, 3, 4));
        s2.fromJson(json);

        org.junit.jupiter.api.Assertions.assertTrue(s2.isUseAccent());
    }

    @Test
    void colorSettingRoundTripsSyncThroughJson() {
        ColorSetting s = new ColorSetting("c", "d", new Color(200, 100, 50, 128));
        s.setSync(false);
        com.google.gson.JsonElement json = s.toJson();

        ColorSetting s2 = new ColorSetting("c", "d", new Color(1, 2, 3, 4));
        org.junit.jupiter.api.Assertions.assertTrue(s2.isSync(), "a fresh colour starts synced");
        s2.fromJson(json);

        org.junit.jupiter.api.Assertions.assertFalse(s2.isSync(), "a saved Sync: Off survives the load");
        s2.reset();
        org.junit.jupiter.api.Assertions.assertTrue(s2.isSync(), "reset goes back to synced");
    }

    enum Seq {None, Strict, Strong}

    @Test
    void anEnumReadsAnOldToggleThroughItsAliases() {
        EnumSetting<Seq> setting = new EnumSetting<>("Sequential", "", Seq.None).alias("true", Seq.Strong).alias("false", Seq.None);
        setting.fromJson(new JsonPrimitive(true));
        org.junit.jupiter.api.Assertions.assertEquals(Seq.Strong, setting.get());
        setting.fromJson(new JsonPrimitive(false));
        org.junit.jupiter.api.Assertions.assertEquals(Seq.None, setting.get());
        setting.fromJson(new JsonPrimitive("Strict"));
        org.junit.jupiter.api.Assertions.assertEquals(Seq.Strict, setting.get());
    }
}
