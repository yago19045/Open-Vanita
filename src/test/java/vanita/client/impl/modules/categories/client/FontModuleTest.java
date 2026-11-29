package vanita.client.impl.modules.categories.client;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;
import vanita.client.impl.util.font.FontConfig;
import vanita.client.impl.util.font.FontStyle;
import vanita.client.impl.util.font.ShadowMode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FontModuleTest {

    @Test
    void exposesClientMetadata() {
        FontModule module = new FontModule();

        assertEquals("Font", module.getName());
        assertEquals("Configures text rendered by Vanita.", module.getDescription());
        assertEquals(Module.Category.CLIENT, module.getCategory());
        assertFalse(module.isHidden());
        assertSame(module, FontModule.INSTANCE);
    }

    @Test
    void snapshotsStableDefaults() {
        FontModule module = new FontModule();

        FontConfig snapshot = module.snapshot(2);

        assertEquals(new FontConfig("Verdana", 18, FontStyle.Plain, 0, 0, 0, 0,
                ShadowMode.Default, 0.5f, 2), snapshot);
        assertEquals(1.0f, snapshot.effectiveShadowOffset());
    }

    @Test
    void showsCustomShadowOffsetOnlyForCustomShadowMode() {
        FontModule module = new FontModule();

        assertFalse(module.shadowOffset.isVisible());
        module.shadow.set(ShadowMode.Custom);

        assertTrue(module.shadowOffset.isVisible());
    }

    @Test
    void allowsTogglingAntiAlias() {
        FontModule module = new FontModule();

        assertTrue(module.antiAlias.get());
        assertTrue(module.snapshot(2).antiAlias());

        module.antiAlias.set(false);
        assertFalse(module.antiAlias.get());
        assertFalse(module.snapshot(2).antiAlias());
    }
}
