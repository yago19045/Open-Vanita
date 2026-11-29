package vanita.client.impl.modules.categories.player;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class ReplenishTest {

    @Test
    void exposesMetadataAndTheSpecDefaults() {
        Replenish module = new Replenish();

        assertEquals("Replenish", module.getName());
        assertEquals(Module.Category.PLAYER, module.getCategory());

        assertEquals(50, module.percent.getInt());
        assertEquals(2, module.delay.getInt());

        assertNull(module.percent.getParent());
        assertNull(module.delay.getParent());
    }
}
