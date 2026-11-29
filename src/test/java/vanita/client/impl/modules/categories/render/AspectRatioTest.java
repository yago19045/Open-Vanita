package vanita.client.impl.modules.categories.render;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class AspectRatioTest {

    @Test
    void metadataAndDefaults() {
        AspectRatio module = new AspectRatio();
        assertEquals("AspectRatio", module.getName());
        assertEquals(Module.Category.RENDER, module.getCategory());
        assertEquals(AspectRatio.Mode.FourByThree, module.mode.get());
        assertEquals(4.0f / 3.0f, module.getRatio(), 1e-6);
    }

    @Test
    void modeCalculations() {
        AspectRatio module = new AspectRatio();

        module.mode.set(AspectRatio.Mode.SixteenByNine);
        assertEquals(16.0f / 9.0f, module.getRatio(), 1e-6);

        module.mode.set(AspectRatio.Mode.SixteenByTen);
        assertEquals(16.0f / 10.0f, module.getRatio(), 1e-6);

        module.mode.set(AspectRatio.Mode.OneByOne);
        assertEquals(1.0f, module.getRatio(), 1e-6);

        module.mode.set(AspectRatio.Mode.FiveByFour);
        assertEquals(5.0f / 4.0f, module.getRatio(), 1e-6);

        module.mode.set(AspectRatio.Mode.TwentyOneByNine);
        assertEquals(21.0f / 9.0f, module.getRatio(), 1e-6);

        module.mode.set(AspectRatio.Mode.Custom);
        module.ratio.set(1.5f);
        assertEquals(1.5f, module.getRatio(), 1e-6);
    }
}
