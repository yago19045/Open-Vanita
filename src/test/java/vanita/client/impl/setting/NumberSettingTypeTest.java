package vanita.client.impl.setting;

import org.junit.jupiter.api.Test;
import vanita.client.impl.setting.settings.NumberSetting;

import static org.junit.jupiter.api.Assertions.*;

class NumberSettingTypeTest {

    @Test
    void intDefaultWithFractionalStepTakesDecimals() {
        // KillAura Delay: num("Delay", 0.1, 1, 1, 0.05) only took 0 and 1.
        NumberSetting delay = new NumberSetting("Delay", "", 0.1, 1, 1, 0.05);
        delay.set(0.7);
        assertEquals(0.7, delay.getDouble(), 1e-9);
        assertInstanceOf(Double.class, delay.get());
    }

    @Test
    void intRangeWithHalfStepTakesHalves() {
        NumberSetting damage = new NumberSetting("MinDamage", "", 0, 36, 6, 0.5);
        damage.set(6.5);
        assertEquals(6.5, damage.getDouble(), 1e-9);
        assertEquals(36.0, damage.getMax().doubleValue(), 1e-9);
    }

    @Test
    void displayIfMinStillMatchesAfterPromotion() {
        NumberSetting lethal = new NumberSetting("Lethal", "", 0, 5, 0, 0.1, "Off", null);
        assertEquals("Off", lethal.getRenderText());
    }

    @Test
    void wholeNumberSettingsStayInts() {
        NumberSetting range = new NumberSetting("Range", "", 1, 256, 60, 1);
        range.set(7.9);
        assertEquals(7, range.get());
        assertInstanceOf(Integer.class, range.get());
    }
}
