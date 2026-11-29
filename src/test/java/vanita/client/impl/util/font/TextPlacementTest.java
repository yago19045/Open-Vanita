package vanita.client.impl.util.font;

import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TextPlacementTest {
    @Test
    void effectiveScaleIsThePoseScaleTimesTheGuiScale() {
        assertEquals(2.0f, TextPlacement.effectiveScale(new Matrix3x2f(), 2), 1e-4f);
        assertEquals(3.0f, TextPlacement.effectiveScale(new Matrix3x2f().scale(1.5f), 2), 1e-4f);
        assertEquals(2.0f, TextPlacement.effectiveScale(new Matrix3x2f().rotate(0.7f), 2), 1e-4f);
    }

    @Test
    void textAtTheGuiScaleUsesTheBaseRaster() {
        for (int guiScale = 1; guiScale <= 6; guiScale++) {
            float base = TextPlacement.baseOversample(guiScale, 18);
            assertEquals(3.0f * guiScale, base);
            assertEquals(base, TextPlacement.oversample(guiScale, guiScale, 18));
            // Shrunken and slightly enlarged text keeps it too; no scale animation should build a raster of its own.
            assertEquals(base, TextPlacement.oversample(0.25f * guiScale, guiScale, 18));
            assertEquals(base, TextPlacement.oversample(1.5f * guiScale, guiScale, 18));
        }
    }

    @Test
    void enlargedTextGetsADenserRaster() {
        assertEquals(12.0f, TextPlacement.oversample(4.0f, 2, 18));
        assertEquals(24.0f, TextPlacement.oversample(8.0f, 2, 12));
    }

    @Test
    void anAnimationOverEveryScaleBuildsOnlyAFewRasters() {
        Set<Float> rasters = new HashSet<>();
        for (float effective = 0; effective < 200; effective += 0.01f) {
            rasters.add(TextPlacement.oversample(effective, 2, 18));
        }
        assertEquals(3, rasters.size(), rasters.toString());
    }

    @Test
    void everyRasterFitsAnAtlasPage() {
        for (int guiScale : new int[]{1, 2, 4, 9}) {
            for (int fontSize : new int[]{1, 18, 48, 96}) {
                for (float effective : new float[]{0, guiScale, 100}) {
                    float pixels = TextPlacement.oversample(effective, guiScale, fontSize) * fontSize / 2.0f;
                    assertTrue(pixels <= TextPlacement.MAX_FONT_PIXELS, "font of " + pixels + " pixels");
                }
            }
        }
    }

    @Test
    void aCappedDenserRasterIsTheBaseRaster() {
        // 4K with a large font: the base is already at the limit, so there is nothing denser to build.
        assertEquals(TextPlacement.baseOversample(4, 48), TextPlacement.oversample(40f, 4, 48));
    }

    @Test
    void shadowsSitAboutOneScreenPixelAway() {
        assertEquals(1.0f, TextPlacement.effectOffset(1));
        assertEquals(0.5f, TextPlacement.effectOffset(2));
        assertEquals(2.0f / 3.0f, TextPlacement.effectOffset(3), 1e-6f);
        assertEquals(0.5f, TextPlacement.effectOffset(4));
        assertEquals(1.0f, TextPlacement.effectOffset(0));
    }
}
