package vanita.client.impl.setting;

import org.junit.jupiter.api.Test;
import vanita.client.impl.setting.settings.NumberSetting;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NumberSettingSuffixTest {

    @Test
    void suffixIsAppendedToTheShownValue() {
        NumberSetting range = new NumberSetting("Range", "", 1, 256, 60, 1).withSuffix("m");
        assertEquals("60m", range.getRenderText());
    }

    @Test
    void withoutSuffixTheValueIsUnchanged() {
        assertEquals("60", new NumberSetting("Range", "", 1, 256, 60, 1).getRenderText());
    }

    @Test
    void displayIfMinWinsOverTheSuffix() {
        NumberSetting setting = new NumberSetting("Delay", "", 0, 10, 0, 1, "Off", null).withSuffix("m");
        assertEquals("Off", setting.getRenderText());
    }

    @Test
    void suffixDoesNotChangeTheSavedValue() {
        NumberSetting range = new NumberSetting("Range", "", 1, 256, 60, 1).withSuffix("m");
        assertEquals(60, range.toJson().getAsInt());
    }
}
