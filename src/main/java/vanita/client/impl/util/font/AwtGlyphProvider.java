package vanita.client.impl.util.font;

import com.mojang.blaze3d.font.GlyphProvider;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.ints.IntSets;

import java.util.Objects;

public final class AwtGlyphProvider implements GlyphProvider {
    private final SystemFontResolver.ResolvedFonts fonts;
    private final float effectOffset;
    private final AwtGlyphRasterizer rasterizer;
    private final IntSet supportedGlyphs;
    private final FontLineMetrics lineMetrics;

    public AwtGlyphProvider(SystemFontResolver.ResolvedFonts fonts, float oversample, boolean antiAlias) {
        this(fonts, oversample, antiAlias, 1.0f);
    }

    /** @param effectOffset how far, in GUI units, a shadow or a bold stroke sits from the glyph */
    public AwtGlyphProvider(SystemFontResolver.ResolvedFonts fonts, float oversample, boolean antiAlias,
                            float effectOffset) {
        this.fonts = Objects.requireNonNull(fonts, "fonts");
        this.effectOffset = effectOffset;
        this.rasterizer = new AwtGlyphRasterizer(fonts, oversample, antiAlias);
        this.lineMetrics = rasterizer.lineMetrics();
        IntSet supported = new IntOpenHashSet();
        // FontSet.reload lays out every supported glyph on the client thread, only to index widths
        // for obfuscated (§k) text. Indexing the whole BMP (~58k glyphs) froze the game for seconds
        // on every reload, so advertise printable Latin-1 only; FontSet still asks getGlyph for
        // any other code point on demand.
        for (int codePoint = 0x20; codePoint <= 0xFF; codePoint++) {
            if (canDisplay(codePoint)) {
                supported.add(codePoint);
            }
        }
        supportedGlyphs = IntSets.unmodifiable(supported);
    }

    public AwtGlyphProvider(SystemFontResolver.ResolvedFonts fonts, float oversample) {
        this(fonts, oversample, true);
    }

    @Override
    public AwtGlyph getGlyph(int codePoint) {
        return canDisplay(codePoint) ? new AwtGlyph(rasterizer.advance(codePoint), effectOffset,
                () -> rasterizer.rasterize(codePoint)) : null;
    }

    public FontLineMetrics lineMetrics() {
        return lineMetrics;
    }

    public AwtGlyphRasterizer rasterizer() {
        return rasterizer;
    }

    @Override
    public IntSet getSupportedGlyphs() {
        return supportedGlyphs;
    }

    private boolean canDisplay(int codePoint) {
        return Character.isValidCodePoint(codePoint)
                && !(codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE)
                && !Character.isISOControl(codePoint)
                && fonts.forCodePoint(codePoint).canDisplay(codePoint);
    }
}
