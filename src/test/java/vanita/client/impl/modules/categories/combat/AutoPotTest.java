package vanita.client.impl.modules.categories.combat;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoPotTest {

    @Test
    void exposesMetadataAndDefaults() {
        AutoPot module = new AutoPot();

        assertEquals("AutoPot", module.getName());
        assertEquals(Module.Category.COMBAT, module.getCategory());
        assertTrue(module.autoDisable.get());
    }
}
