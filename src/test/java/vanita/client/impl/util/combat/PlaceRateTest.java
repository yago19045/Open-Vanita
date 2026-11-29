package vanita.client.impl.util.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaceRateTest {
    @Test
    void offAlwaysAllows() {
        PlaceRate rate = new PlaceRate();
        for (int i = 0; i < 10; i++) rate.placed(i);
        assertTrue(rate.allows(10, 0));
    }

    @Test
    void placesAreSpacedEvenly() {
        PlaceRate rate = new PlaceRate();
        rate.placed(0);
        assertFalse(rate.allows(200, 4));
        assertTrue(rate.allows(250, 4));
        assertTrue(rate.allows(245, 4));
    }

    @Test
    void neverMoreThanTheLimitInASecond() {
        PlaceRate rate = new PlaceRate();
        int placed = 0;
        java.util.List<Long> times = new java.util.ArrayList<>();
        // One check a tick for five seconds.
        for (long t = 0; t < 5000; t += 50) {
            if (rate.allows(t, 4)) {
                rate.placed(t);
                times.add(t);
                placed++;
            }
        }
        for (int i = 4; i < times.size(); i++) {
            assertTrue(times.get(i) - times.get(i - 4) >= 1050, "five places within a second at " + times.get(i));
        }
        // Four every 1050 ms: 250, 250, 250, 300 ms apart.
        assertEquals(20, placed);
    }
}
