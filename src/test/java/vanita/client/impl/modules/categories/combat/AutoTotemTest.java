package vanita.client.impl.modules.categories.combat;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;
import vanita.client.impl.util.combat.TotemRules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoTotemTest {

    @Test
    void exposesMetadataAndTheSpecDefaults() {
        AutoTotem module = new AutoTotem();

        assertEquals("AutoTotem", module.getName());
        assertEquals(Module.Category.COMBAT, module.getCategory());

        assertEquals(TotemRules.Kind.Totem, module.mode.get());
        assertTrue(module.gappleBind.get());
        assertTrue(module.health.get());
        assertEquals(16.0, module.safeHealth.getDouble(), 1e-9);
        assertTrue(module.crystal.get());
        assertTrue(module.fall.get());
        assertEquals(0, module.delay.getInt());
        assertEquals(0, module.hotbarSlot.getInt());

        // SafeHealth is in Health; the rest sit at the top level.
        assertSame(module.health, module.safeHealth.getParent());
        assertEquals("Health/SafeHealth", module.safeHealth.getPath());
        assertNull(module.mode.getParent());
        assertNull(module.gappleBind.getParent());
        assertNull(module.health.getParent());
        assertNull(module.crystal.getParent());
        assertNull(module.fall.getParent());
        assertNull(module.delay.getParent());
        assertNull(module.hotbarSlot.getParent());

        // GappleBind's items and SwapBack sit inside it: a sword by default, the old behaviour.
        assertTrue(module.bindSword.get());
        assertFalse(module.bindPickaxe.get());
        assertFalse(module.bindCrystal.get());
        assertTrue(module.swapBack.get());
        assertSame(module.gappleBind, module.bindCrystal.getParent());
        assertEquals("GappleBind/Crystal", module.bindCrystal.getPath());
    }

    @Test
    void aSwapWaitsForItsRoundTripBeforeAnotherCanGo() {
        assertEquals(1000 + AutoTotem.CONFIRM_MS, AutoTotem.confirmDeadline(1000, 0));
        assertEquals(1000 + AutoTotem.CONFIRM_MS + 300, AutoTotem.confirmDeadline(1000, 150));
        assertEquals(1000 + AutoTotem.CONFIRM_MS, AutoTotem.confirmDeadline(1000, -1));
    }

    @Test
    void theTotemIsHeldFor200MsLikeFuture() {
        assertEquals(200L, AutoTotem.HOLD_MS);
        assertTrue(AutoTotem.holding(1_200L, 1_000L));
        assertFalse(AutoTotem.holding(1_200L, 1_200L));
        assertFalse(AutoTotem.holding(0L, 1_000L));
    }
}
