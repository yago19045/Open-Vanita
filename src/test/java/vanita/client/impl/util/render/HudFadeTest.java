package vanita.client.impl.util.render;

import org.junit.jupiter.api.Test;
import java.awt.Color;
import static org.junit.jupiter.api.Assertions.*;
import static vanita.client.impl.util.render.HudFade.Mode.*;

class HudFadeTest {
    private Color sample(HudFade.Mode mode, long time, int index, boolean mix, int count) {
        return HudFade.color(mode, time, index, 90, 100, mix, count, Color.RED, Color.BLUE, Color.GREEN, Color.WHITE);
    }

    @Test void fixedColourDoesNotDependOnTimeOrRow() {
        assertEquals(Color.RED, sample(None, 500, 5, true, 4));
    }

    @Test void pulseReachesBothEndpointsAndLoops() {
        assertEquals(Color.RED, sample(Pulse, 0, 0, true, 4));
        assertEquals(Color.BLUE, sample(Pulse, 500, 0, true, 4));
        assertEquals(Color.RED, sample(Pulse, 1000, 0, true, 4));
    }

    @Test void rawRespectsPaletteSizeAndMixing() {
        assertEquals(Color.BLUE, sample(Raw, 500, 0, false, 2));
        assertEquals(Color.GREEN, sample(Raw, 500, 0, false, 4));
        assertEquals(new Color(128, 0, 128), sample(Raw, 125, 0, true, 4));
        assertEquals(Color.RED, sample(Raw, 125, 0, false, 4));
    }

    @Test void spatialOffsetMatchesTimeAndAnimationLoops() {
        for (HudFade.Mode mode : new HudFade.Mode[]{Pulse, Rainbow, Raw}) {
            assertEquals(sample(mode, 250, 0, true, 4), sample(mode, 0, 1, true, 4));
            assertEquals(sample(mode, 250, 0, true, 4), sample(mode, 1250, 0, true, 4));
        }
    }
}
