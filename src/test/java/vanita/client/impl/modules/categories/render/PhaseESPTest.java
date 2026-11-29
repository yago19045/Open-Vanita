package vanita.client.impl.modules.categories.render;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.render.PhaseESP.Safety;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhaseESPTest {

    @Test
    void exposesMetadataAndDefaults() {
        PhaseESP module = new PhaseESP();

        assertEquals("PhaseESP", module.getName());
        assertEquals(Module.Category.RENDER, module.getCategory());
        assertTrue(module.outline.get());
    }

    @Test
    void bedrockInTheBlockAndUnderItIsSafe() {
        assertEquals(Safety.SAFE, PhaseESP.safety(true, true, true, true));
    }

    @Test
    void anyOtherBlastProofPairIsSemiSafe() {
        assertEquals(Safety.SEMI, PhaseESP.safety(true, true, false, true));
        assertEquals(Safety.SEMI, PhaseESP.safety(true, true, true, false));
        assertEquals(Safety.SEMI, PhaseESP.safety(true, true, false, false));
    }

    @Test
    void openOrBreakableUnderTheBlockIsUnsafe() {
        assertEquals(Safety.UNSAFE, PhaseESP.safety(false, false, true, false));
        assertEquals(Safety.UNSAFE, PhaseESP.safety(true, false, true, false));
    }
}
