package vanita.client.impl.theme;

import org.junit.jupiter.api.Test;

import java.awt.Color;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShadeTest {
    private static final Color RED = new Color(255, 0, 0);

    private static void assertRgb(int r, int g, int b, Color c) {
        assertEquals(r, c.getRed(), 1, "red");
        assertEquals(g, c.getGreen(), 1, "green");
        assertEquals(b, c.getBlue(), 1, "blue");
    }

    @Test
    void noneKeepsTheColourAndTakesTheAlpha() {
        Color c = Shade.NONE.apply(new Color(10, 20, 30, 255), 40);
        assertRgb(10, 20, 30, c);
        assertEquals(40, c.getAlpha());
    }

    @Test
    void alphaIsClamped() {
        assertEquals(255, Shade.NONE.apply(RED, 300).getAlpha());
        assertEquals(0, Shade.NONE.apply(RED, -5).getAlpha());
    }

    @Test
    void complementTurnsHalfway() {
        assertRgb(0, 255, 255, Shade.COMPLEMENT.apply(RED, 255));
    }

    @Test
    void darkerAndDeep() {
        assertRgb(153, 0, 0, Shade.DARKER.apply(RED, 255));
        assertRgb(64, 26, 26, Shade.DEEP.apply(RED, 255));
    }

    @Test
    void lighterAndPaleMixWithWhite() {
        assertRgb(255, 102, 102, Shade.LIGHTER.apply(RED, 255));
        assertRgb(255, 191, 191, Shade.PALE.apply(RED, 255));
    }

    @Test
    void mutedLosesSaturation() {
        assertRgb(179, 116, 116, Shade.MUTED.apply(RED, 255));
    }

    private static double luminance(Color c) {
        double[] v = {c.getRed(), c.getGreen(), c.getBlue()};
        for (int i = 0; i < 3; i++) {
            double s = v[i] / 255.0;
            v[i] = s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }

    private static double contrast(Color a, Color b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    /** The Keybinds shades: PALE key text on DEEP free keys and DARKER bound keys, SHIFT selection apart from bound. */
    @Test
    void keybindTextReadsOnBothKeyShades() {
        Color accent = new Color(167, 123, 234);
        Color text = Shade.PALE.apply(accent, 255);
        assertTrue(contrast(text, Shade.DEEP.apply(accent, 255)) >= 4.5);
        assertTrue(contrast(text, Shade.DARKER.apply(accent, 255)) >= 4.5);
        assertNotEquals(Shade.DARKER.apply(accent, 255).getRGB(), Shade.SHIFT.apply(accent, 255).getRGB());
    }

    @Test
    void shiftsTurnTheHueBothWays() {
        assertRgb(255, 122, 0, Shade.SHIFT.apply(RED, 255));
        assertRgb(255, 0, 122, Shade.SHIFT_BACK.apply(RED, 255));
    }
}
