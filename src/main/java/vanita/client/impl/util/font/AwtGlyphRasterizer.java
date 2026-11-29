package vanita.client.impl.util.font;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.LineMetrics;
import java.awt.image.BufferedImage;
import java.util.Objects;

/**
 * Rasterizes the font's true outlines, unhinted, well above screen resolution; the GUI text shader reduces them to
 * exact pixel coverage. Advances are fractional and don't depend on the raster size, so layout doesn't either.
 */
public final class AwtGlyphRasterizer {
    /**
     * Transparent raster pixels kept around every glyph. The atlas is sampled with a linear filter and the glyph quad
     * covers exactly the bitmap, so ink touching the bitmap edge had its smoothing cut off at the quad edge, and the
     * filter read the atlas' uninitialised gaps; with a margin the whole falloff is drawn. The shader's samples spread
     * as text shrinks, and this keeps them on the glyph's own margin down to well under a third of the raster size.
     */
    public static final int PADDING = 4;

    private final SystemFontResolver.ResolvedFonts fonts;
    private final float oversample;
    private final boolean antiAlias;
    private final FontRenderContext context;

    /** @param oversample raster pixels per GUI unit, which {@code fonts} must have been resolved for */
    public AwtGlyphRasterizer(SystemFontResolver.ResolvedFonts fonts, float oversample, boolean antiAlias) {
        this.fonts = Objects.requireNonNull(fonts, "fonts");
        this.oversample = oversample > 0 ? oversample : 1;
        this.antiAlias = antiAlias;
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = probe.createGraphics();
        try {
            configure(graphics);
            context = graphics.getFontRenderContext();
        } finally {
            graphics.dispose();
        }
    }

    public AwtGlyphRasterizer(SystemFontResolver.ResolvedFonts fonts, float oversample) {
        this(fonts, oversample, true);
    }

    public boolean antiAlias() {
        return antiAlias;
    }

    public GlyphRaster rasterize(int codePoint) {
        GlyphVector glyphs = layout(codePoint);
        Rectangle bounds = glyphs.getPixelBounds(context, 0, 0);
        float advance = (float) glyphs.getGlyphPosition(glyphs.getNumGlyphs()).getX() / oversample;
        if (bounds.width == 0 || bounds.height == 0) {
            return new GlyphRaster(0, 0, new int[0], advance, bounds.x / oversample, -bounds.y / oversample, oversample);
        }
        int width = bounds.width + 2 * PADDING;
        int height = bounds.height + 2 * PADDING;
        float bearingLeft = (bounds.x - PADDING) / oversample;
        float bearingTop = (PADDING - bounds.y) / oversample;

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            configure(graphics);
            graphics.setColor(Color.WHITE);
            graphics.drawGlyphVector(glyphs, PADDING - bounds.x, PADDING - bounds.y);
        } finally {
            graphics.dispose();
        }
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        return new GlyphRaster(width, height, pixels, advance, bearingLeft, bearingTop, oversample);
    }

    /** FontSet indexes advances for all supported characters without needing any pixels. */
    public float advance(int codePoint) {
        GlyphVector glyphs = layout(codePoint);
        return (float) glyphs.getGlyphPosition(glyphs.getNumGlyphs()).getX() / oversample;
    }

    public FontLineMetrics lineMetrics() {
        LineMetrics metrics = fonts.primary().getLineMetrics("Ag", context);
        return new FontLineMetrics(metrics.getAscent() / oversample,
                metrics.getDescent() / oversample, metrics.getLeading() / oversample);
    }

    private GlyphVector layout(int codePoint) {
        Font font = fonts.forCodePoint(codePoint);
        char[] chars = Character.toChars(codePoint);
        return font.layoutGlyphVector(context, chars, 0, chars.length, Font.LAYOUT_LEFT_TO_RIGHT);
    }

    private void configure(Graphics2D graphics) {
        if (antiAlias) {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY);
        } else {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
            graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_DEFAULT);
            graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
        }
    }
}
