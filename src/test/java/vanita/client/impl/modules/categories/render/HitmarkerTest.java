package vanita.client.impl.modules.categories.render;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;

import static org.junit.jupiter.api.Assertions.*;

class HitmarkerTest {

    @Test
    void testHitmarkerProperties() {
        Hitmarker hitmarker = new Hitmarker();
        assertEquals("Hitmarker", hitmarker.getName());
        assertEquals(Module.Category.RENDER, hitmarker.getCategory());
        assertNotNull(hitmarker.length);
        assertNotNull(hitmarker.duration);
        assertNotNull(hitmarker.color);
        assertNotNull(hitmarker.playSound);
        assertTrue(hitmarker.players.get());
        assertFalse(hitmarker.monsters.get());
        assertFalse(hitmarker.animals.get());
        assertFalse(hitmarker.crystals.get());
    }
}

