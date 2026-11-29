package vanita.client.impl.modules.categories.combat;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;
import vanita.client.impl.util.player.HotbarSwap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class AutoExpTest {

    @Test
    void exposesMetadataAndTheSpecDefaults() {
        AutoExp module = new AutoExp();

        assertEquals("AutoExp", module.getName());
        assertEquals(Module.Category.COMBAT, module.getCategory());

        assertEquals(HotbarSwap.SwapMode.Silent, module.swap.get());
        assertEquals(0, module.delay.getInt());
        assertFalse(module.stop.get());
        assertEquals(80, module.durability.getInt());
        assertFalse(module.disable.get());

        // Durability and Disable are in Stop; the rest sit at the top level.
        assertSame(module.stop, module.durability.getParent());
        assertSame(module.stop, module.disable.getParent());
        assertEquals("Stop/Durability", module.durability.getPath());
        assertEquals("Stop/Disable", module.disable.getPath());
        assertNull(module.swap.getParent());
        assertNull(module.delay.getParent());
        assertNull(module.stop.getParent());

        // Off, it never reports a throw (KillAura reads this every hit).
        assertFalse(AutoExp.threwThisTick());
    }
}
