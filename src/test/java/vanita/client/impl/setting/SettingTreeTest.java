package vanita.client.impl.setting;

import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.StringSetting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingTreeTest {

    @Test
    void childIsHiddenUntilParentIsExpanded() {
        GroupSetting colors = new GroupSetting("Colors", "");
        BooleanSetting smooth = new BooleanSetting("Smooth", "", true).in(colors);

        assertFalse(smooth.isVisible());
        colors.setExpanded(true);
        assertTrue(smooth.isVisible());
        assertSame(colors, smooth.getParent());
    }

    @Test
    void grandchildRespectsGrandparent() {
        GroupSetting targets = new GroupSetting("Targets", "");
        BooleanSetting crystals = new BooleanSetting("Crystals", "", true).in(targets);
        NumberSetting range = new NumberSetting("Range", "", 1, 256, 60, 1).in(crystals);

        crystals.setExpanded(true);
        assertFalse(range.isVisible());
        targets.setExpanded(true);
        assertTrue(range.isVisible());
        crystals.setExpanded(false);
        assertFalse(range.isVisible());
    }

    @Test
    void ownVisibilityStillApplies() {
        GroupSetting group = new GroupSetting("Group", "");
        group.setExpanded(true);
        BooleanSetting hidden = new BooleanSetting("Hidden", "", () -> false, true).in(group);

        assertFalse(hidden.isVisible());
    }

    @Test
    void pathJoinsParentNames() {
        GroupSetting targets = new GroupSetting("Targets", "");
        BooleanSetting crystals = new BooleanSetting("Crystals", "", true).in(targets);
        NumberSetting range = new NumberSetting("Range", "", 1, 256, 60, 1).in(crystals);
        NumberSetting global = new NumberSetting("Range", "", 1, 256, 60, 1);

        assertEquals("Targets/Crystals/Range", range.getPath());
        assertEquals("Targets/Crystals", crystals.getPath());
        assertEquals("Range", global.getPath());
        assertNull(global.getParent());
    }

    @Test
    void booleanReportsChildrenOnceOneIsAdded() {
        BooleanSetting image = new BooleanSetting("Image", "", false);
        assertFalse(image.hasChildren());

        new StringSetting("File", "", "image.png").in(image);
        assertTrue(image.hasChildren());
    }

    @Test
    void booleanJsonIsStillOnlyTheValue() {
        BooleanSetting image = new BooleanSetting("Image", "", false);
        new StringSetting("File", "", "image.png").in(image);
        image.setExpanded(true);

        assertEquals(new JsonPrimitive(false), image.toJson());
    }

    @Test
    void groupSavesAndLoadsExpandedState() {
        GroupSetting saved = new GroupSetting("Glow", "");
        assertFalse(saved.isExpanded());
        assertTrue(saved.hasChildren());
        saved.setExpanded(true);
        assertEquals(new JsonPrimitive(true), saved.toJson());

        GroupSetting loaded = new GroupSetting("Glow", "");
        loaded.fromJson(new JsonPrimitive(true));
        assertTrue(loaded.isExpanded());
    }

    @Test
    void settingCannotBeItsOwnParent() {
        BooleanSetting self = new BooleanSetting("Self", "", false);
        assertThrows(IllegalArgumentException.class, () -> self.in(self));
    }
}
