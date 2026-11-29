package vanita.client.impl.gui.paint;

import org.junit.jupiter.api.Test;
import vanita.client.impl.theme.ClientTheme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

class GuiPainterTest {
    @Test
    void customDrawsNothingItself() {
        GuiPainter p = GuiPainter.CUSTOM;
        assertFalse(p.frame(null, 0, 0, 10, 5, 20, "Combat", 3, 1, 255));
        assertFalse(p.moduleRow(null, 0, 0, 10, 10, 1f, 1f, 255));
        assertFalse(p.toggle(null, 0, 0, 10, 10, 1f, 255));
        assertFalse(p.slider(null, 0, 0, 10, 10, 0.5f, 255));
        assertFalse(p.hover(null, 0, 0, 10, 10, 1f, 255));
        assertFalse(p.choiceRow(null, 0, 0, 10, 10, 255));
        assertFalse(p.settingsFrame(null, 0, 10, 10, 40, 1f, 255));
        assertFalse(p.scrollBar(null, 0, 0, 2, 10, 255));
        assertFalse(p.hudPlate(null, 0, 0, 10, 10, 255));
        assertEquals(0f, p.toggleRoom());
    }

    @Test
    void customThemeUsesTheCustomPainter() {
        assertSame(GuiPainter.CUSTOM, ClientTheme.CUSTOM.painter());
    }

    @Test
    void liquidGlassUsesTheGlassPainter() {
        assertSame(GlassPainter.INSTANCE, ClientTheme.LIQUID_GLASS.painter());
        assertEquals(14f, GlassPainter.INSTANCE.toggleRoom());
    }

    @Test
    void fadeScalesOnlyTheAlpha() {
        assertEquals(0x80123456, GuiPainter.fade(0xFF123456, 128f / 255f));
        assertEquals(0x00123456, GuiPainter.fade(0xFF123456, -1f));
        assertEquals(0x40123456, GuiPainter.fade(0x40123456, 2f));
    }
}
