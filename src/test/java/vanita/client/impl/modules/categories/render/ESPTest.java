package vanita.client.impl.modules.categories.render;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;

import static org.junit.jupiter.api.Assertions.*;

class ESPTest {

    @Test
    void testESPProperties() {
        ESP esp = new ESP();
        assertEquals("ESP", esp.getName());
        assertEquals(Module.Category.RENDER, esp.getCategory());
        assertNotNull(esp.box);
        assertNotNull(esp.boxFill);
        assertNotNull(esp.boxWidth);
        assertNotNull(esp.boxOutlineColor);
        assertNotNull(esp.skeleton);
        assertNotNull(esp.skeletonWidth);
        assertNotNull(esp.skeletonColor);
        assertNotNull(esp.selfSkeleton);
        assertNotNull(esp.players);
        assertTrue(esp.skeleton.get());
        assertTrue(esp.box.get());
        assertTrue(esp.players.get());
    }
}

