package vanita.client.impl.util.font;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FontConfigTest {

    private static FontConfig config(int guiScale) {
        return new FontConfig("Verdana", 18, FontStyle.Plain, true, 0, 0, 0, 0,
                ShadowMode.Default, 0.5f, guiScale);
    }

    @Test
    void guiScaleChangeRequiresNewRaster() {
        assertFalse(config(2).sameRaster(config(3)));
        assertTrue(config(2).sameRaster(config(2)));
    }
}
