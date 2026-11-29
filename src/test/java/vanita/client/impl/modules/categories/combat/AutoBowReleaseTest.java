package vanita.client.impl.modules.categories.combat;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AutoBowReleaseTest {

    @Test
    void exposesMetadataAndDefaults() {
        AutoBowRelease module = new AutoBowRelease();

        assertEquals("AutoBowRelease", module.getName());
        assertEquals(Module.Category.COMBAT, module.getCategory());
        assertEquals(5, module.delay.getInt());
    }
}
