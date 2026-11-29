package vanita.client.impl.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.fail;

class ConfigPathTest {

    private final GroupSetting targets = new GroupSetting("Targets", "");
    private final BooleanSetting crystals = new BooleanSetting("Crystals", "", true).in(targets);
    private final NumberSetting crystalRange = new NumberSetting("Range", "", 1, 256, 60, 1).in(crystals);
    private final BooleanSetting items = new BooleanSetting("Items", "", false).in(targets);
    private final NumberSetting itemRange = new NumberSetting("Range", "", 1, 256, 30, 1).in(items);
    private final NumberSetting globalRange = new NumberSetting("Range", "", 1, 256, 60, 1);
    private final List<Setting<?>> all = List.of(globalRange, targets, crystals, crystalRange, items, itemRange);

    @Test
    void sameNameChildrenGetDistinctKeys() {
        JsonObject json = SettingsJson.write(all, (setting, e) -> fail(e));

        assertEquals(6, json.size());
        assertEquals(60, json.get("Range").getAsInt());
        assertEquals(60, json.get("Targets/Crystals/Range").getAsInt());
        assertEquals(30, json.get("Targets/Items/Range").getAsInt());
        assertEquals(false, json.get("Targets").getAsBoolean());
    }

    @Test
    void aSettingMovedOutOfAGroupKeepsItsValue() {
        NumberSetting damage = new NumberSetting("MinDamage", "", 1, 36, 4, 1);
        JsonObject json = new JsonObject();
        json.addProperty("Damage/MinDamage", 20);

        SettingsJson.read(json, List.of(damage), (setting, e) -> fail(e));

        assertEquals(20, damage.getInt());
    }

    @Test
    void anAmbiguousMovedKeyIsLeftAlone() {
        NumberSetting damage = new NumberSetting("MinDamage", "", 1, 36, 4, 1);
        JsonObject json = new JsonObject();
        json.addProperty("Place/MinDamage", 20);
        json.addProperty("Break/MinDamage", 30);

        SettingsJson.read(json, List.of(damage), (setting, e) -> fail(e));

        assertEquals(4, damage.getInt());
    }

    @Test
    void readRestoresEachPath() {
        JsonObject json = new JsonObject();
        json.addProperty("Range", 100);
        json.addProperty("Targets/Crystals/Range", 40);
        json.addProperty("Targets/Items/Range", 10);
        json.addProperty("Targets", true);

        SettingsJson.read(json, all, (setting, e) -> fail(e));

        assertEquals(100, globalRange.getInt());
        assertEquals(40, crystalRange.getInt());
        assertEquals(10, itemRange.getInt());
        assertEquals(true, targets.isExpanded());
    }

    @Test
    void oldFlatConfigStillLoadsTopLevelSettings() {
        JsonObject old = new JsonObject();
        old.addProperty("Range", 90);

        SettingsJson.read(old, all, (setting, e) -> fail(e));

        assertEquals(90, globalRange.getInt());
        assertEquals(60, crystalRange.getInt());
    }

    @Test
    void failingSettingIsReportedAndTheRestStillLoads() {
        Setting<String> broken = new Setting<>("Broken", "", null, "x") {
            @Override
            public JsonElement toJson() {
                throw new IllegalStateException("save");
            }

            @Override
            public void fromJson(JsonElement element) {
                throw new IllegalStateException("load");
            }
        };
        List<Setting<?>> settings = List.of(broken, globalRange);
        List<Setting<?>> failed = new ArrayList<>();

        JsonObject json = SettingsJson.write(settings, (setting, e) -> failed.add(setting));
        assertEquals(1, json.size());

        JsonObject in = new JsonObject();
        in.add("Broken", new JsonPrimitive("y"));
        in.addProperty("Range", 20);
        SettingsJson.read(in, settings, (setting, e) -> failed.add(setting));

        assertEquals(2, failed.size());
        assertSame(broken, failed.get(0));
        assertSame(broken, failed.get(1));
        assertEquals(20, globalRange.getInt());
    }
}
