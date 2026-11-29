package vanita.client.impl.gui.splash;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * The splash's pictures, made on the CPU as alpha masks: the "Vanita" wordmark (an installed font's true outlines,
 * through AWT like the client's own text), soft glows (blurred alpha) and the moon's halo. Colour is left to the
 * draw colour: {@link SplashTextures} uploads a mask as white with its alpha. Thread safe; nothing here touches the
 * GPU, so it runs on {@link #WORKER} while the game loads.
 */
final class SplashImages {
    /**
     * Runs each job on a daemon thread of its own: the game's worker pool is busy with the very loading the splash
     * covers, and a job queued behind it would come too late.
     */
    static final Executor WORKER = job -> {
        Thread thread = new Thread(job, "Vanita splash");
        thread.setDaemon(true);
        thread.start();
    };

    /** Display faces for the wordmark, tried in order; the logical sans serif is always there. */
    private static final Face[] FACES = {
            new Face("Segoe UI Semibold", Font.PLAIN),
            new Face("Segoe UI", Font.BOLD),
            new Face("Helvetica Neue", Font.BOLD),
            new Face("Inter", Font.BOLD),
            new Face("Ubuntu", Font.BOLD),
            new Face("Noto Sans", Font.BOLD),
            new Face("DejaVu Sans", Font.BOLD),
            new Face(Font.SANS_SERIF, Font.BOLD),
    };
    /** Extra space between the letters, in ems. */
    private static final float TRACKING = 0.02f;
    /** The wordmark glow's blur radius, as a share of the letters' height. */
    private static final float TEXT_GLOW_RADIUS = 0.09f;
    /** A pixel at least this opaque (of 255) counts as part of the picture for its ink box. */
    private static final int INK_ALPHA = 16;

    private SplashImages() {}

    /** A picture as opacity, 0 to 1, row by row. */
    record Mask(int width, int height, float[] alpha) {
        float at(int x, int y) {
            return alpha[y * width + x];
        }
    }

    /** Where the visible part of a picture is, as fractions of its width and height. */
    record Box(float left, float top, float right, float bottom) {
        float width() {
            return right - left;
        }

        float height() {
            return bottom - top;
        }

        float centerX() {
            return (left + right) / 2;
        }

        float centerY() {
            return (top + bottom) / 2;
        }
    }

    /** The letters and their glow, on canvases of one size; {@code ink} is where the letters are. */
    record Wordmark(Mask text, Mask glow, Box ink) {}

    private record Face(String family, int style) {}

    /**
     * {@code text} in white at {@code size} pixels to the em, with room around it for the glow, which is the letters
     * blurred by {@link #TEXT_GLOW_RADIUS} of their height.
     */
    static Wordmark wordmark(String text, float size) {
        FontRenderContext context = new FontRenderContext(null, true, true);
        Shape outline = new TextLayout(text, wordmarkFont(size), context).getOutline(null);
        Rectangle2D ink = outline.getBounds2D();
        int radius = Math.max(1, Math.round((float) ink.getHeight() * TEXT_GLOW_RADIUS));
        int margin = glowMargin(radius);
        int width = (int) Math.ceil(ink.getWidth()) + 2 * margin;
        int height = (int) Math.ceil(ink.getHeight()) + 2 * margin;

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            // The true outline, unhinted: it is drawn scaled and at fractional positions, never on the pixel grid.
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            graphics.setColor(Color.WHITE);
            graphics.translate(margin - ink.getX(), margin - ink.getY());
            graphics.fill(outline);
        } finally {
            graphics.dispose();
        }

        float[] alpha = alphaOf(image.getRGB(0, 0, width, height, null, 0, width));
        float[] glow = alpha.clone();
        blur(glow, width, height, radius);
        Box box = new Box(margin / (float) width, margin / (float) height,
                (float) (margin + ink.getWidth()) / width, (float) (margin + ink.getHeight()) / height);
        return new Wordmark(new Mask(width, height, alpha), new Mask(width, height, glow), box);
    }

    /** The first of {@link #FACES} installed, at {@code size} pixels to the em, kerned and lightly tracked. */
    static Font wordmarkFont(float size) {
        for (Face face : FACES) {
            Font font = new Font(face.family(), face.style(), 1);
            // An unknown family comes back as the default one rather than failing.
            if (face.family().equals(Font.SANS_SERIF) || font.getFamily(Locale.ROOT).equalsIgnoreCase(face.family())) {
                return font.deriveFont(Map.of(
                        TextAttribute.SIZE, size,
                        TextAttribute.TRACKING, TRACKING,
                        TextAttribute.KERNING, TextAttribute.KERNING_ON));
            }
        }
        throw new IllegalStateException("no sans serif font");
    }

    /** A round glow, opaque at the centre and fading to nothing at the edge of the {@code size} square. */
    static Mask halo(int size) {
        float[] alpha = new float[size * size];
        float radius = size / 2f;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = (x + 0.5f - radius) / radius, dy = (y + 0.5f - radius) / radius;
                float falloff = Math.max(0, 1 - (dx * dx + dy * dy));
                // Cubed: close to a gaussian, but reaching zero (with no slope) exactly at the edge.
                alpha[y * size + x] = falloff * falloff * falloff;
            }
        }
        return new Mask(size, size, alpha);
    }

    /** {@code mask} blurred by {@code radius}, on a canvas grown by {@link #glowMargin} on every side to hold it. */
    static Mask glow(Mask mask, int radius) {
        int margin = glowMargin(radius);
        int width = mask.width() + 2 * margin, height = mask.height() + 2 * margin;
        float[] alpha = new float[width * height];
        for (int y = 0; y < mask.height(); y++) {
            System.arraycopy(mask.alpha(), y * mask.width(), alpha, (y + margin) * width + margin, mask.width());
        }
        blur(alpha, width, height, radius);
        return new Mask(width, height, alpha);
    }

    /** How far a {@link #blur} of {@code radius} spreads: three passes of it, and a pixel to spare. */
    static int glowMargin(int radius) {
        return 3 * radius + 2;
    }

    /** The alpha of an ARGB picture, averaged down to {@code size} by {@code size}. */
    static Mask downsample(int[] argb, int width, int height, int size) {
        float[] alpha = new float[size * size];
        for (int y = 0; y < size; y++) {
            int top = y * height / size, bottom = Math.max(top + 1, (y + 1) * height / size);
            for (int x = 0; x < size; x++) {
                int left = x * width / size, right = Math.max(left + 1, (x + 1) * width / size);
                float sum = 0;
                for (int sy = top; sy < bottom; sy++) {
                    for (int sx = left; sx < right; sx++) sum += (argb[sy * width + sx] >>> 24) / 255f;
                }
                alpha[y * size + x] = sum / ((right - left) * (bottom - top));
            }
        }
        return new Mask(size, size, alpha);
    }

    /** The box around an ARGB picture's visible pixels; all of it when nothing shows. */
    static Box inkBounds(int[] argb, int width, int height) {
        int left = width, top = height, right = -1, bottom = -1;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if ((argb[y * width + x] >>> 24) < INK_ALPHA) continue;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
            }
        }
        if (right < 0) return new Box(0, 0, 1, 1);
        return new Box(left / (float) width, top / (float) height, (right + 1) / (float) width, (bottom + 1) / (float) height);
    }

    /**
     * Blurs {@code alpha} in place: three box blurs of {@code radius} each way, close to a gaussian of about that
     * radius. Outside the picture counts as clear, so keep a {@link #glowMargin} of clear pixels round what shows.
     */
    static void blur(float[] alpha, int width, int height, int radius) {
        float[] rows = new float[alpha.length];
        for (int pass = 0; pass < 3; pass++) {
            boxBlur(alpha, rows, height, width, radius, 1, width);
            boxBlur(rows, alpha, width, height, radius, width, 1);
        }
    }

    /**
     * One box blur along {@code lines} lines of {@code length} values each: within a line the values are {@code step}
     * apart, and one line starts {@code lineStep} after the last.
     */
    private static void boxBlur(float[] from, float[] to, int lines, int length, int radius, int step, int lineStep) {
        float scale = 1f / (2 * radius + 1);
        for (int line = 0; line < lines; line++) {
            int base = line * lineStep;
            float sum = 0;
            for (int i = 0; i <= Math.min(radius, length - 1); i++) sum += from[base + i * step];
            for (int i = 0; i < length; i++) {
                to[base + i * step] = sum * scale;
                int entering = i + radius + 1, leaving = i - radius;
                if (entering < length) sum += from[base + entering * step];
                if (leaving >= 0) sum -= from[base + leaving * step];
            }
        }
    }

    private static float[] alphaOf(int[] argb) {
        float[] alpha = new float[argb.length];
        for (int i = 0; i < argb.length; i++) alpha[i] = (argb[i] >>> 24) / 255f;
        return alpha;
    }
}
