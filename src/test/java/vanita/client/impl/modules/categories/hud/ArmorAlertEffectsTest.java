package vanita.client.impl.modules.categories.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArmorAlertEffectsTest {

    @Test
    void armorAlertWarnsAtPercentOrLess() {
        assertTrue(ArmorAlert.low(20, 20));
        assertTrue(ArmorAlert.low(5, 20));
        assertFalse(ArmorAlert.low(21, 20));
        assertEquals("Armor is low! 12%", ArmorAlert.line(12));
    }

    @Test
    void effectsShowRomanLevelsAndTimeLeft() {
        assertEquals("", Effects.level(0));
        assertEquals(" II", Effects.level(1));
        assertEquals(" V", Effects.level(4));
        assertEquals(" 256", Effects.level(255));
        assertEquals("1:30", Effects.duration(1800, false));
        assertEquals("0:05", Effects.duration(100, false));
        assertEquals("1:00:00", Effects.duration(72000, false));
        assertEquals("**:**", Effects.duration(-1, true));
    }
}
