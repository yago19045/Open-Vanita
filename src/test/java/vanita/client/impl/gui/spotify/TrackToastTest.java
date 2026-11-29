package vanita.client.impl.gui.spotify;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrackToastTest {

    @Test
    void slidesInWaitsAndSlidesOut() {
        assertEquals(0f, TrackToast.slide(-1));
        assertEquals(0f, TrackToast.slide(0), 1e-6);
        float early = TrackToast.slide(100);
        assertTrue(early > 0f && early < 1f);
        assertEquals(1f, TrackToast.slide(1000));
        assertEquals(1f, TrackToast.slide(TrackToast.SHOW_MS - TrackToast.OUT_MS));
        assertTrue(TrackToast.slide(2900) < 1f);
        assertEquals(0f, TrackToast.slide(TrackToast.SHOW_MS));
    }
}
