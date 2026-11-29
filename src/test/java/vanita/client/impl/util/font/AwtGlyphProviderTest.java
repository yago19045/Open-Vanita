package vanita.client.impl.util.font;

import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class AwtGlyphProviderTest {

    /**
     * FontSet.reload lays out every supported glyph on the client thread to build its
     * obfuscated-text width index. Advertising the whole BMP froze the game for seconds.
     */
    @Test
    void constructionOnlyIndexesTheSmallObfuscationPool() {
        AtomicInteger lookups = new AtomicInteger();
        Font counting = new Font(Font.SANS_SERIF, Font.PLAIN, 18) {
            @Override
            public boolean canDisplay(int codePoint) {
                lookups.incrementAndGet();
                return super.canDisplay(codePoint);
            }
        };

        AwtGlyphProvider provider = new AwtGlyphProvider(new SystemFontResolver.ResolvedFonts(counting, List.of()), 2);

        assertTrue(lookups.get() < 1_000, "construction probed " + lookups.get() + " code points");
        assertTrue(provider.getSupportedGlyphs().size() <= 256);
        assertTrue(provider.getSupportedGlyphs().contains('A'));
    }

    @Test
    void glyphsOutsideTheIndexStillResolveOnDemand() {
        AwtGlyphProvider provider = new AwtGlyphProvider(
                new SystemFontResolver.ResolvedFonts(new Font(Font.SANS_SERIF, Font.PLAIN, 18), List.of()), 2);

        assertFalse(provider.getSupportedGlyphs().contains(0x20AC));
        assertNotNull(provider.getGlyph(0x20AC));
        assertNull(provider.getGlyph('\n'));
    }
}
