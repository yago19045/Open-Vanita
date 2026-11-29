package vanita.client.impl.gui.splash;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SplashImagesTest {
    @Test
    void blurSpreadsAlphaEvenlyWithoutLosingAny() {
        int size = 41, center = 20;
        float[] alpha = new float[size * size];
        alpha[center * size + center] = 1;
        SplashImages.blur(alpha, size, size, 3);

        assertEquals(1, sum(alpha), 1e-4);
        assertTrue(alpha[center * size + center] < 0.1f);
        assertEquals(alpha[center * size + center - 3], alpha[center * size + center + 3], 1e-6);
        assertEquals(alpha[(center - 3) * size + center], alpha[center * size + center - 3], 1e-6);
        assertEquals(0, alpha[0], 1e-6);
    }

    @Test
    void theGlowCanvasHoldsAllOfTheBlur() {
        float[] square = new float[16];
        Arrays.fill(square, 1);
        SplashImages.Mask glow = SplashImages.glow(new SplashImages.Mask(4, 4, square), 2);

        assertEquals(4 + 2 * SplashImages.glowMargin(2), glow.width());
        assertEquals(16, sum(glow.alpha()), 1e-3);
        for (int x = 0; x < glow.width(); x++) {
            assertEquals(0, glow.at(x, 0), 1e-6);
            assertEquals(0, glow.at(x, glow.height() - 1), 1e-6);
        }
    }

    @Test
    void inkBoundsFindTheVisiblePixels() {
        int width = 10, height = 8;
        int[] argb = new int[width * height];
        for (int y = 2; y < 5; y++) {
            for (int x = 3; x < 7; x++) argb[y * width + x] = 0xFF2252B6;
        }
        argb[0] = 0x05FFFFFF;

        assertEquals(new SplashImages.Box(0.3f, 0.25f, 0.7f, 0.625f), SplashImages.inkBounds(argb, width, height));
        assertEquals(new SplashImages.Box(0, 0, 1, 1), SplashImages.inkBounds(new int[4], 2, 2));
    }

    @Test
    void downsampleAveragesTheAlpha() {
        int[] argb = {0xFF000000, 0x00FFFFFF, 0xFF000000, 0xFF000000};
        assertEquals(0.75f, SplashImages.downsample(argb, 2, 2, 1).at(0, 0), 1e-6);
    }

    @Test
    void theHaloFadesFromTheCentreToNothingAtTheEdge() {
        SplashImages.Mask halo = SplashImages.halo(64);
        assertTrue(halo.at(32, 32) > 0.99f);
        assertTrue(halo.at(63, 32) < 0.01f);
        assertEquals(0, halo.at(0, 0));
        for (int x = 33; x < 64; x++) assertTrue(halo.at(x, 32) <= halo.at(x - 1, 32));
    }

    @Test
    void theWordmarkIsLettersInItsInkBoxWithRoomForTheGlow() {
        SplashImages.Wordmark wordmark = SplashImages.wordmark("Vanita", 64);
        SplashImages.Mask text = wordmark.text();
        SplashImages.Box ink = wordmark.ink();
        assertTrue(ink.width() * text.width() > 2 * ink.height() * text.height());

        int left = (int) Math.floor(ink.left() * text.width()), right = (int) Math.ceil(ink.right() * text.width());
        int top = (int) Math.floor(ink.top() * text.height()), bottom = (int) Math.ceil(ink.bottom() * text.height());
        float inside = 0;
        for (int y = 0; y < text.height(); y++) {
            for (int x = 0; x < text.width(); x++) {
                if (x >= left && x < right && y >= top && y < bottom) inside += text.at(x, y);
                else assertEquals(0, text.at(x, y), 1e-6);
            }
        }
        assertTrue(inside > 0);

        SplashImages.Mask glow = wordmark.glow();
        assertEquals(text.width(), glow.width());
        float spread = 0;
        for (int y = 0; y < glow.height(); y++) {
            for (int x = 0; x < glow.width(); x++) {
                if (x < left || x >= right || y < top || y >= bottom) spread += glow.at(x, y);
            }
        }
        assertTrue(spread > 1);
        for (int x = 0; x < glow.width(); x++) assertEquals(0, glow.at(x, 0), 1e-4);
    }

    private static float sum(float[] values) {
        float sum = 0;
        for (float value : values) sum += value;
        return sum;
    }
}
