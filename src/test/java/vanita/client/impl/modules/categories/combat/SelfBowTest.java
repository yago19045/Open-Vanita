package vanita.client.impl.modules.categories.combat;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;

import static org.junit.jupiter.api.Assertions.*;

class SelfBowTest {

    @Test
    void testSelfBowProperties() {
        SelfBow bow = new SelfBow();
        assertEquals("SelfBow", bow.getName());
        assertEquals(Module.Category.COMBAT, bow.getCategory());
        assertNotNull(bow.mode);
        assertNotNull(bow.chargeTicks);
        assertNotNull(bow.delay);
        assertNotNull(bow.swapBack);
        assertNotNull(bow.speedBuff);
        assertTrue(bow.swapBack.get());
        assertEquals(SelfBow.AimMode.Rotate, bow.mode.get());
    }
}

