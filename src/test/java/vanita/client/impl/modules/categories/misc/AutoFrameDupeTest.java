package vanita.client.impl.modules.categories.misc;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;

import static org.junit.jupiter.api.Assertions.*;

class AutoFrameDupeTest {

    @Test
    void testAutoFrameDupeProperties() {
        AutoFrameDupe dupe = new AutoFrameDupe();
        assertEquals("AutoFrameDupe", dupe.getName());
        assertEquals(Module.Category.MISC, dupe.getCategory());
        assertNotNull(dupe.item);
        assertNotNull(dupe.mode);
        assertNotNull(dupe.placeAtFeet);
        assertNotNull(dupe.delay);
        assertNotNull(dupe.range);
        assertNotNull(dupe.silentSwap);
        assertTrue(dupe.placeAtFeet.get());
        assertTrue(dupe.silentSwap.get());
        assertEquals(AutoFrameDupe.DupeItem.Totem, dupe.item.get());
    }
}

