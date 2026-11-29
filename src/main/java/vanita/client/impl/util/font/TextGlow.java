package vanita.client.impl.util.font;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import vanita.client.EntryPoint;
import vanita.client.mixin.AbstractTextureAccessor;

import java.util.HashMap;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * A soft glow behind text: each character's glyph, gaussian-blurred once into its own texture and kept, then drawn
 * tinted with one blit per character. Built from the same rasterizer as the custom font, so it follows its shape.
 */
public final class TextGlow {

    /** Blurring spreads thin strokes out thin; this brings the glow back up before the tint's alpha. */
    private static final float GAIN = 2.2f;

    private record Glow(Identifier id, int width, int height, float left, float top, float oversample) {
    }

    private record Key(int codePoint, float radius) {}

    private static final Map<Key, Glow> GLOWS = new HashMap<>();
    private static AwtGlyphRasterizer cachedFor;
    private static int generation;

    private TextGlow() {
    }

    /**
     * Draws the glow of {@code text} laid out from the font's own origin ({@code x}, {@code y}, offsets already applied),
     * spreading about {@code radius} GUI pixels, in {@code argb}.
     */
    public static void draw(GuiGraphicsExtractor graphics, AwtGlyphRasterizer rasterizer, String text, float x, float y,
                            float radius, int argb) {
        if (argb >>> 24 == 0) return;
        // HUD and nametags may use different radii in the same frame; keep both textures alive.
        if (rasterizer != cachedFor) clear(rasterizer);
        float pen = x;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            Key key = new Key(codePoint, radius);
            // A blank glyph is cached too: computeIfAbsent would rasterize it again on every draw.
            if (!GLOWS.containsKey(key)) GLOWS.put(key, bake(rasterizer, codePoint, radius));
            Glow glow = GLOWS.get(key);
            if (glow != null) {
                // Vanilla puts a glyph's top 7 units under the origin, less its bearing.
                float gx = pen + glow.left();
                float gy = y + 7f - glow.top();
                graphics.pose().pushMatrix();
                graphics.pose().translate(gx, gy);
                graphics.pose().scale(1f / glow.oversample(), 1f / glow.oversample());
                graphics.blit(RenderPipelines.GUI_TEXTURED, glow.id(), 0, 0, 0f, 0f, glow.width(), glow.height(),
                        glow.width(), glow.height(), argb);
                graphics.pose().popMatrix();
            }
            pen += rasterizer.advance(codePoint);
        }
    }

    private static void clear(AwtGlyphRasterizer rasterizer) {
        for (Glow glow : GLOWS.values()) {
            if (glow != null) MC.getTextureManager().release(glow.id());
        }
        GLOWS.clear();
        cachedFor = rasterizer;
        generation++;
    }

    /** The blurred glyph, padded so the blur is not cut; null for a glyph with no pixels. */
    private static Glow bake(AwtGlyphRasterizer rasterizer, int codePoint, float radius) {
        GlyphRaster raster = rasterizer.rasterize(codePoint);
        if (raster.width() == 0 || raster.height() == 0) return null;
        float os = raster.oversample();
        float sigma = Math.max(0.5f, radius * os * 0.5f);
        int pad = (int) Math.ceil(sigma * 3);
        int w = raster.width() + pad * 2;
        int h = raster.height() + pad * 2;

        float[] alpha = new float[w * h];
        int[] argb = raster.argb();
        for (int py = 0; py < raster.height(); py++) {
            for (int px = 0; px < raster.width(); px++) {
                alpha[(py + pad) * w + px + pad] = (argb[py * raster.width() + px] >>> 24) / 255f;
            }
        }
        float[] kernel = kernel(sigma, pad);
        alpha = blur(alpha, w, h, kernel, pad, true);
        alpha = blur(alpha, w, h, kernel, pad, false);

        NativeImage image = new NativeImage(w, h, false);
        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                int a = Math.round(Math.min(1f, alpha[py * w + px] * GAIN) * 255);
                image.setPixel(px, py, a << 24 | 0xFFFFFF);
            }
        }
        Identifier id = Identifier.fromNamespaceAndPath(EntryPoint.MOD_ID,
                "glow/" + generation + "_" + codePoint + "_" + Integer.toHexString(Float.floatToIntBits(radius)));
        MC.getTextureManager().register(id, new DynamicTexture(() -> "vanita glow " + codePoint, image));
        AbstractTexture texture = MC.getTextureManager().getTexture(id);
        if (texture instanceof AbstractTextureAccessor accessor) {
            accessor.setSampler(RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        }
        return new Glow(id, w, h, raster.bearingLeft() - pad / os, raster.bearingTop() + pad / os, os);
    }

    private static float[] kernel(float sigma, int radius) {
        float[] k = new float[radius * 2 + 1];
        float sum = 0;
        for (int i = -radius; i <= radius; i++) {
            k[i + radius] = (float) Math.exp(-(i * i) / (2 * sigma * sigma));
            sum += k[i + radius];
        }
        for (int i = 0; i < k.length; i++) k[i] /= sum;
        return k;
    }

    /** One pass of a separable gaussian blur, along rows or along columns. */
    private static float[] blur(float[] src, int w, int h, float[] kernel, int radius, boolean horizontal) {
        float[] out = new float[src.length];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float sum = 0;
                for (int k = -radius; k <= radius; k++) {
                    int sx = horizontal ? x + k : x;
                    int sy = horizontal ? y : y + k;
                    if (sx < 0 || sy < 0 || sx >= w || sy >= h) continue;
                    sum += src[sy * w + sx] * kernel[k + radius];
                }
                out[y * w + x] = sum;
            }
        }
        return out;
    }
}
