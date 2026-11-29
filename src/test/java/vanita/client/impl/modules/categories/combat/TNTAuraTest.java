package vanita.client.impl.modules.categories.combat;

import org.junit.jupiter.api.Test;
import vanita.client.impl.setting.Setting;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TNTAuraTest {
    @Test
    void expandingTargetsShowsEveryCageControl() {
        TNTAura module = new TNTAura();
        module.targets.setExpanded(true);
        for (Setting<?> setting : List.of(module.floor, module.legs, module.face, module.head, module.roof, module.antiStep)) {
            assertTrue(module.getSettings().contains(setting), setting.getName());
            assertSame(module.targets, setting.getParent(), setting.getName());
            assertTrue(setting.isVisible(), setting.getName());
        }
        module.targets.setExpanded(false);
        assertFalse(module.head.isVisible());
    }
}
