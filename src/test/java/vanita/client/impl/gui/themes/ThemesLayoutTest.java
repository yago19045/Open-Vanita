package vanita.client.impl.gui.themes;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ThemesLayoutTest {
    @Test
    void rowsStackWithAGap() {
        assertArrayEquals(new int[] {24, 142}, ThemesLayout.tops(new int[] {100, 200}, 24, 18));
    }

    @Test
    void contentHasAMarginAtBothEnds() {
        assertEquals(366, ThemesLayout.contentHeight(new int[] {100, 200}, 24, 18));
    }

    @Test
    void scrollStaysInsideTheContent() {
        assertEquals(66f, ThemesLayout.clampScroll(500f, 366, 300));
        assertEquals(0f, ThemesLayout.clampScroll(-5f, 366, 300));
        assertEquals(0f, ThemesLayout.clampScroll(10f, 200, 300));
    }

    @Test
    void wheelTurnsOnlyOverACardRow() {
        int[] tops = {24, 142};
        assertEquals(0, ThemesLayout.rowAt(50, tops, 16, 150));
        assertEquals(0, ThemesLayout.rowAt(200, tops, 16, 150));
        assertEquals(-1, ThemesLayout.rowAt(25, tops, 16, 150));
        assertEquals(1, ThemesLayout.rowAt(300, tops, 16, 150));
        assertEquals(-1, ThemesLayout.rowAt(319, tops, 16, 150));
    }

    @Test
    void pickerSitsUnderTheWheelOfTheGivenTop() {
        assertEquals(266, ThemesLayout.below(24, 242));
        assertEquals(-200, ThemesLayout.below(-442, 242));
    }

    @Test
    void fractionIsClamped() {
        assertEquals(0f, ThemesLayout.fraction(5, 10, 100));
        assertEquals(0.5f, ThemesLayout.fraction(60, 10, 100));
        assertEquals(1f, ThemesLayout.fraction(200, 10, 100));
    }
}
