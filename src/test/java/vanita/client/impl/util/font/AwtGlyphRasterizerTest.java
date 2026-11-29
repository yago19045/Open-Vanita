package vanita.client.impl.util.font;

import com.mojang.blaze3d.font.GlyphBitmap;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.UnbakedGlyph;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.GpuFormat;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class AwtGlyphRasterizerTest {
    @Test
    void glyphInfoDoesNotRasterizeUntilBake() {
        AtomicInteger rasterizations = new AtomicInteger();
        AwtGlyphRasterizer rasterizer = rasterizer(2);
        AwtGlyph glyph = new AwtGlyph(rasterizer.advance('A'), 1, () -> {
            rasterizations.incrementAndGet();
            return rasterizer.rasterize('A');
        });

        assertTrue(glyph.info().getAdvance() > 0);
        assertEquals(glyph.info().getAdvance(), glyph.info().getAdvance());
        assertEquals(0, rasterizations.get());
        GlyphBitmap[] captured = new GlyphBitmap[1];
        glyph.bake(new UnbakedGlyph.Stitcher() {
            @Override
            public BakedGlyph stitch(GlyphInfo info, GlyphBitmap bitmap) {
                captured[0] = bitmap;
                return null;
            }

            @Override
            public BakedGlyph getMissing() {
                throw new AssertionError("Visible A must be stitched");
            }
        });
        assertEquals(1, rasterizations.get());
        assertTrue(captured[0].getPixelWidth() > 0);
        assertTrue(captured[0].getPixelHeight() > 0);
    }

    @Test
    void providerAdvanceMatchesRasterIncludingSpaceAndSupplementaryCharacters() {
        AwtGlyphProvider provider = new AwtGlyphProvider(fonts(2), 2);
        AwtGlyphRasterizer rasterizer = rasterizer(2);
        for (int codePoint : new int[]{'A', ' ', 0x2665, 0x1f600}) {
            AwtGlyph glyph = provider.getGlyph(codePoint);
            if (glyph != null) {
                assertEquals(rasterizer.rasterize(codePoint).advance(), glyph.info().getAdvance());
            }
        }
    }

    @Test
    void logicalHeightGrowsWithSizeAndRemainsIndependentOfGuiScale() {
        FontLineMetrics small = rasterizer(1, 18).lineMetrics();
        FontLineMetrics large = rasterizer(1, 48).lineMetrics();
        FontLineMetrics scaled = rasterizer(3, 48).lineMetrics();

        assertTrue(large.height() > small.height());
        assertEquals(large.height(), scaled.height());
        assertEquals(large.ascent(), scaled.ascent(), 0.02f);
        assertEquals(large.descent(), scaled.descent(), 0.02f);
        assertEquals(large.leading(), scaled.leading(), 0.02f);
        assertTrue(large.height() >= large.ascent() + large.descent() + large.leading());
        assertTrue(large.height() < large.ascent() + large.descent() + large.leading() + 1);
        assertEquals(large.ascent(), 7 + large.drawOffset(), 0.0001f);
        for (int codePoint : new int[]{'A', 'g', 'j', 0xc9}) {
            GlyphRaster glyph = rasterizer(3, 48).rasterize(codePoint);
            // The ink, inside the transparent margin.
            float pad = AwtGlyphRasterizer.PADDING / glyph.oversample();
            float top = scaled.ascent() - glyph.bearingTop() + pad;
            float bottom = top + glyph.height() / glyph.oversample() - 2 * pad;
            assertTrue(top >= -1.0f / glyph.oversample(), "glyph above logical ascent");
            assertTrue(bottom <= scaled.height(), "glyph below logical line height");
        }
    }
    @Test
    void rasterizesVisibleA() {
        GlyphRaster glyph = rasterizer(2).rasterize('A');

        assertTrue(glyph.width() > 0 && glyph.height() > 0);
        assertTrue(glyph.advance() > 0);
        assertTrue(glyph.hasVisiblePixel());
        assertEquals(glyph.width() * glyph.height(), glyph.argb().length);
        assertTrue(glyph.bearingTop() > 0);
    }

    @Test
    void glyphsKeepATransparentMarginForTheLinearFilter() {
        int pad = AwtGlyphRasterizer.PADDING;
        for (int codePoint : new int[]{'A', 'W', 'g', 'l', '|'}) {
            GlyphRaster glyph = rasterizer(2).rasterize(codePoint);
            int[] argb = glyph.argb();
            int width = glyph.width();
            int height = glyph.height();
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (x < pad || y < pad || x >= width - pad || y >= height - pad) {
                        assertEquals(0, argb[y * width + x] >>> 24,
                                "coverage at the edge of " + Character.toString(codePoint) + " (" + x + ", " + y + ")");
                    }
                }
            }
            assertTrue(glyph.hasVisiblePixel());
        }
    }

    @Test
    void theMarginDoesNotMoveTheGlyph() {
        GlyphRaster glyph = rasterizer(2).rasterize('A');
        Font font = fonts(2).primary();
        java.awt.Rectangle ink = font.layoutGlyphVector(new java.awt.font.FontRenderContext(null, true, true),
                new char[]{'A'}, 0, 1, Font.LAYOUT_LEFT_TO_RIGHT).getPixelBounds(null, 0, 0);
        float pad = AwtGlyphRasterizer.PADDING / glyph.oversample();
        // The ink stays where it was; only transparent pixels were added around it.
        assertEquals(ink.x / glyph.oversample() - pad, glyph.bearingLeft(), 1e-4f);
        assertEquals(-ink.y / glyph.oversample() + pad, glyph.bearingTop(), 1e-4f);
        assertEquals(ink.width + 2 * AwtGlyphRasterizer.PADDING, glyph.width());
        assertEquals(ink.height + 2 * AwtGlyphRasterizer.PADDING, glyph.height());
    }

    @Test
    void spaceHasAdvanceWithoutAllocatingPixels() {
        GlyphRaster space = rasterizer(2).rasterize(' ');

        assertTrue(space.advance() > 0);
        assertEquals(0, space.width());
        assertEquals(0, space.height());
        assertEquals(0, space.argb().length);
        assertFalse(space.hasVisiblePixel());
    }

    @Test
    void unsupportedHeartUsesResolverFallbackWithoutThrowing() {
        Font primaryWithoutHeart = new Font(Font.MONOSPACED, Font.PLAIN, 18) {
            @Override
            public boolean canDisplay(int codePoint) {
                return codePoint != 0x2665 && super.canDisplay(codePoint);
            }
        };
        Font fallback = new Font(Font.SANS_SERIF, Font.BOLD, 26);
        var fonts = new SystemFontResolver.ResolvedFonts(primaryWithoutHeart, List.of(fallback));
        GlyphRaster glyph = assertDoesNotThrow(() -> new AwtGlyphRasterizer(fonts, 2).rasterize(0x2665));
        GlyphRaster expected = new AwtGlyphRasterizer(
                new SystemFontResolver.ResolvedFonts(fallback, List.of()), 2).rasterize(0x2665);

        assertTrue(glyph.advance() > 0);
        assertTrue(glyph.hasVisiblePixel());
        assertEquals(expected.advance(), glyph.advance());
        assertArrayEquals(expected.argb(), glyph.argb());
    }

    @Test
    void guiScaleChangesResolutionButPreservesAdvanceAndBearings() {
        GlyphRaster normal = rasterizer(1).rasterize('A');
        GlyphRaster scaled = rasterizer(3).rasterize('A');

        assertEquals(normal.advance(), scaled.advance(), 0.02f);
        // The margin is a fixed count of raster pixels, so it is compared without it: the ink keeps its place.
        assertEquals(inkLeft(normal), inkLeft(scaled), 1.0f);
        assertEquals(inkTop(normal), inkTop(scaled), 1.0f);
        assertTrue(scaled.height() > normal.height());
        assertEquals(3.0f, scaled.oversample());
    }

    @Test
    void advancesAreFractionalAndTheSameAtEveryRasterSize() {
        AwtGlyphRasterizer reference = new AwtGlyphRasterizer(fonts(1, 6), 6);
        boolean fractional = false;
        for (float oversample : new float[]{3, 4.5f, 6, 12, 24}) {
            AwtGlyphRasterizer rasterizer = new AwtGlyphRasterizer(fonts(1, oversample), oversample);
            for (int codePoint : new int[]{'A', 'e', 'g', 'i', 'W', ' ', '1', 0xc9}) {
                float advance = rasterizer.advance(codePoint);
                assertEquals(reference.advance(codePoint), advance, 0.02f,
                        Character.toString(codePoint) + " at " + oversample);
                assertEquals(advance, rasterizer.rasterize(codePoint).advance());
                fractional |= Math.abs(advance * oversample - Math.round(advance * oversample)) > 1e-2f;
            }
        }
        assertTrue(fractional, "advances were rounded to whole raster pixels");
    }

    @Test
    void outlinesAreNotHintedOntoThePixelGrid() {
        SystemFontResolver resolver = new SystemFontResolver();
        assumeTrue("Verdana".equals(resolver.resolveFamily("Verdana")), "Needs a font with hint instructions");
        FontConfig config = new FontConfig("Verdana", 18, FontStyle.Plain, 0, 0, 0, 0, ShadowMode.None, 0, 1);
        GlyphRaster stem = new AwtGlyphRasterizer(resolver.resolve(config, 1), 1).rasterize('l');
        int row = stem.height() / 2;
        boolean softEdge = false;
        for (int x = 0; x < stem.width(); x++) {
            int coverage = stem.argb()[row * stem.width() + x] >>> 24;
            softEdge |= coverage > 0 && coverage < 255;
        }
        assertTrue(softEdge, "the stem of an l sits exactly on the pixel grid");
    }

    @Test
    void providerPassesItsEffectOffsetToGlyphs() {
        AwtGlyph glyph = new AwtGlyphProvider(fonts(1, 6), 6, true, 0.5f).getGlyph('A');
        assertEquals(0.5f, glyph.info().getShadowOffset());
        assertEquals(0.5f, glyph.info().getBoldOffset());
    }

    private static float inkLeft(GlyphRaster glyph) {
        return glyph.bearingLeft() + AwtGlyphRasterizer.PADDING / glyph.oversample();
    }

    private static float inkTop(GlyphRaster glyph) {
        return glyph.bearingTop() - AwtGlyphRasterizer.PADDING / glyph.oversample();
    }

    @Test
    void rasterPixelsAreImmutableAndVisibilityUsesAlpha() {
        int[] pixels = {0x01ffffff};
        GlyphRaster glyph = new GlyphRaster(1, 1, pixels, 1, 0, 1, 1);
        pixels[0] = 0;
        glyph.argb()[0] = 0;

        assertTrue(glyph.hasVisiblePixel());
        assertFalse(new GlyphRaster(1, 1, new int[]{0x00ffffff}, 1, 0, 1, 1).hasVisiblePixel());
    }

    @Test
    void uploadImageMatchesUncoloredAtlasAndPreservesAlphaCoverage() {
        GlyphRaster raster = new GlyphRaster(3, 1, new int[]{0x00123456, 0x80123456, 0xff123456},
                3, 0, 1, 1);
        NativeImage image = new AwtGlyph(raster).createUploadImage();
        try (image) {
            // The uncolored FontTexture atlas is R8_UNORM: one byte per pixel.
            assertEquals(GpuFormat.R8_UNORM.componentCount(), image.format().components());
            assertEquals(0, Byte.toUnsignedInt(image.getLuminanceOrAlpha(0, 0)));
            assertEquals(128, Byte.toUnsignedInt(image.getLuminanceOrAlpha(1, 0)));
            assertEquals(255, Byte.toUnsignedInt(image.getLuminanceOrAlpha(2, 0)));
        }
        // close() frees the pixels and zeroes the pointer.
        assertEquals(0L, image.getPointer());
    }

    @Test
    void uploadImageRejectsRasterWhosePixelCountDoesNotMatchItsSize() {
        // 2 pixels for a 1x1 raster would write past the 1-byte native image; 0 pixels would leave it unfilled.
        GlyphRaster tooMany = new GlyphRaster(1, 1, new int[]{0xff000000, 0xff000000}, 1, 0, 1, 1);
        GlyphRaster tooFew = new GlyphRaster(2, 1, new int[]{0xff000000}, 1, 0, 1, 1);
        assertThrows(IllegalArgumentException.class, () -> new AwtGlyph(tooMany).createUploadImage());
        assertThrows(IllegalArgumentException.class, () -> new AwtGlyph(tooFew).createUploadImage());
    }

    @Test
    void providerCachesSupportedSetAndRejectsInvalidCodePoints() {
        AwtGlyphProvider provider = new AwtGlyphProvider(fonts(2), 2);

        assertSame(provider.getSupportedGlyphs(), provider.getSupportedGlyphs());
        assertTrue(provider.getSupportedGlyphs().contains('A'));
        assertTrue(provider.getSupportedGlyphs().contains(' '));
        // Only Latin-1 is indexed (see AwtGlyphProvider); other glyphs still resolve on demand.
        assertFalse(provider.getSupportedGlyphs().contains(0x2665));
        assertInstanceOf(AwtGlyph.class, provider.getGlyph(0x2665));
        assertInstanceOf(AwtGlyph.class, provider.getGlyph('A'));
        assertNull(provider.getGlyph(-1));
        assertNull(provider.getGlyph(0xd800));
        assertNull(provider.getGlyph(0x10ffff));
        assertThrows(UnsupportedOperationException.class, () -> provider.getSupportedGlyphs().clear());
    }

    @Test
    void bakedBitmapExposesGuiMetricsAndSpaceDoesNotUseAtlas() {
        GlyphRaster raster = rasterizer(2).rasterize('A');
        AwtGlyph glyph = new AwtGlyph(raster);
        GlyphBitmap[] captured = new GlyphBitmap[1];
        UnbakedGlyph.Stitcher stitcher = new UnbakedGlyph.Stitcher() {
            @Override
            public BakedGlyph stitch(GlyphInfo info, GlyphBitmap bitmap) {
                assertEquals(raster.advance(), info.getAdvance());
                captured[0] = bitmap;
                return null;
            }

            @Override
            public BakedGlyph getMissing() {
                throw new AssertionError("Valid glyph must not use missing glyph");
            }
        };
        glyph.bake(stitcher);

        assertNotNull(captured[0]);
        assertFalse(captured[0].isColored());
        assertEquals(raster.width(), captured[0].getPixelWidth());
        assertEquals(raster.height(), captured[0].getPixelHeight());
        assertEquals(2, captured[0].getOversample());
        assertEquals(raster.bearingLeft(), captured[0].getBearingLeft());
        assertEquals(raster.bearingTop(), captured[0].getBearingTop());
        captured[0] = null;
        GlyphRaster space = rasterizer(2).rasterize(' ');
        BakedGlyph bakedSpace = new AwtGlyph(space).bake(stitcher);
        assertNull(captured[0]);
        assertNotNull(bakedSpace);
        assertEquals(space.advance(), bakedSpace.info().getAdvance());
    }

    private static AwtGlyphRasterizer rasterizer(int scale) {
        return new AwtGlyphRasterizer(fonts(scale), scale);
    }

    private static AwtGlyphRasterizer rasterizer(int scale, int size) {
        FontConfig config = new FontConfig(Font.SANS_SERIF, size, FontStyle.Plain, 0, 0, 0, 0,
                ShadowMode.None, 0, scale);
        return new AwtGlyphRasterizer(new SystemFontResolver(List.of(Font.SANS_SERIF)).resolve(config), scale);
    }

    private static SystemFontResolver.ResolvedFonts fonts(int guiScale, float scale) {
        FontConfig config = new FontConfig(Font.SANS_SERIF, 18, FontStyle.Plain, 0, 0, 0, 0,
                ShadowMode.None, 0, guiScale);
        return new SystemFontResolver(List.of(Font.SANS_SERIF)).resolve(config, scale);
    }

    private static SystemFontResolver.ResolvedFonts fonts(int scale) {
        FontConfig config = new FontConfig(Font.SANS_SERIF, 18, FontStyle.Plain, 0, 0, 0, 0,
                ShadowMode.None, 0, scale);
        return new SystemFontResolver(List.of(Font.SANS_SERIF)).resolve(config);
    }
}
