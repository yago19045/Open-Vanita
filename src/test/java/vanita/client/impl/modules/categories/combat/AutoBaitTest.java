package vanita.client.impl.modules.categories.combat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AutoBaitTest {

    @Test
    void defaults() {
        AutoBait bait = new AutoBait();
        assertEquals("AutoBait", bait.getName());
        assertEquals(3.5, bait.maxDistance.getDouble(), 0.01);
        assertEquals(20, bait.maxTicks.getInt());
        assertEquals(AutoBait.Mode.Rubberband, bait.mode.get());
        assertTrue(bait.holeOnly.get());
        assertTrue(bait.onDamage.get());
        assertTrue(bait.autoDisable.get());
    }
}
