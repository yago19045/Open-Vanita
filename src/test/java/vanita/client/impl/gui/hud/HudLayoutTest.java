package vanita.client.impl.gui.hud;

import org.junit.jupiter.api.Test;

import java.util.function.ToIntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class HudLayoutTest {

    private static final ToIntFunction<String> WIDTH_WITH_OFFSET = text -> text.length() * 5 + 3;

    @Test
    void segmentedWidthCountsTheConfiguredOffsetForEveryDrawCall() {
        int rainbowWidth = Hud.sumSegmentWidths(WIDTH_WITH_OFFSET, "R", "G", "B");

        assertEquals(24, rainbowWidth);
        assertNotEquals(WIDTH_WITH_OFFSET.applyAsInt("RGB"), rainbowWidth);
    }

    @Test
    void alignmentUsesTheSameSegmentedWidthsAsDrawing() {
        int containerWidth = Hud.sumSegmentWidths(WIDTH_WITH_OFFSET, "Label: ", "long value");
        int lineWidth = Hud.sumSegmentWidths(WIDTH_WITH_OFFSET, "FPS: ", "60");

        assertEquals(containerWidth - lineWidth,
                Hud.alignedTextOffset(containerWidth, lineWidth, 1.0f));
        assertEquals(containerWidth / 2 - lineWidth / 2,
                Hud.alignedTextOffset(containerWidth, lineWidth, 0.5f));
        assertEquals((320 - lineWidth) / 2.0f, Hud.centeredTextX(320, lineWidth));
    }
}
