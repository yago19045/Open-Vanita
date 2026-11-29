package vanita.client.impl.util.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import vanita.client.EntryPoint;

import java.util.HashMap;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Anti-aliased GUI shapes. Everything is laid out in real screen pixels rather than GUI units, and curved edges come
 * from small textures whose alpha is each pixel's exact coverage, drawn 1:1, so edges stay smooth at any GUI scale.
 * Client thread.
 */
public final class Shapes {
    /** Subsamples per pixel side when measuring coverage. */
    private static final int SUB = 4;
    private static final Map<String, Identifier> TEXTURES = new HashMap<>();

    private Shapes() {}

    /** A rectangle with round corners, in GUI units. */
    public static void rounded(GuiGraphicsExtractor ctx, float x, float y, float x2, float y2, float radius, int color) {
        if (color >>> 24 == 0) return;
        int s = MC.getWindow().getGuiScale();
        int px = Math.round(x * s);
        int py = Math.round(y * s);
        int px2 = Math.round(x2 * s);
        int py2 = Math.round(y2 * s);
        if (px2 <= px || py2 <= py) return;
        int r = Math.min(Math.round(radius * s), Math.min((px2 - px) / 2, (py2 - py) / 2));

        ctx.pose().pushMatrix();
        ctx.pose().scale(1f / s, 1f / s);
        if (r <= 0) {
            ctx.fill(px, py, px2, py2, color);
        } else {
            ctx.fill(px, py + r, px2, py2 - r, color);
            ctx.fill(px + r, py, px2 - r, py + r, color);
            ctx.fill(px + r, py2 - r, px2 - r, py2, color);
            Identifier circle = circle(r);
            int d = r * 2;
            ctx.blit(RenderPipelines.GUI_TEXTURED, circle, px, py, 0, 0, r, r, d, d, color);
            ctx.blit(RenderPipelines.GUI_TEXTURED, circle, px2 - r, py, r, 0, r, r, d, d, color);
            ctx.blit(RenderPipelines.GUI_TEXTURED, circle, px, py2 - r, 0, r, r, r, d, d, color);
            ctx.blit(RenderPipelines.GUI_TEXTURED, circle, px2 - r, py2 - r, r, r, r, r, d, d, color);
        }
        ctx.pose().popMatrix();
    }

    /**
     * The border of {@link #rounded}: half a GUI pixel thick (one real pixel at least), corners from a ring texture
     * the same way the fill's come from a disc.
     */
    public static void roundedOutline(GuiGraphicsExtractor ctx, float x, float y, float x2, float y2, float radius, int color) {
        if (color >>> 24 == 0) return;
        int s = MC.getWindow().getGuiScale();
        int px = Math.round(x * s);
        int py = Math.round(y * s);
        int px2 = Math.round(x2 * s);
        int py2 = Math.round(y2 * s);
        if (px2 <= px || py2 <= py) return;
        int t = Math.max(1, s / 2);
        int r = Math.min(Math.round(radius * s), Math.min((px2 - px) / 2, (py2 - py) / 2));

        ctx.pose().pushMatrix();
        ctx.pose().scale(1f / s, 1f / s);
        if (r < t) {
            ctx.fill(px, py, px2, py + t, color);
            ctx.fill(px, py2 - t, px2, py2, color);
            ctx.fill(px, py + t, px + t, py2 - t, color);
            ctx.fill(px2 - t, py + t, px2, py2 - t, color);
        } else {
            ctx.fill(px + r, py, px2 - r, py + t, color);
            ctx.fill(px + r, py2 - t, px2 - r, py2, color);
            ctx.fill(px, py + r, px + t, py2 - r, color);
            ctx.fill(px2 - t, py + r, px2, py2 - r, color);
            Identifier ring = ring(r, t);
            int d = r * 2;
            ctx.blit(RenderPipelines.GUI_TEXTURED, ring, px, py, 0, 0, r, r, d, d, color);
            ctx.blit(RenderPipelines.GUI_TEXTURED, ring, px2 - r, py, r, 0, r, r, d, d, color);
            ctx.blit(RenderPipelines.GUI_TEXTURED, ring, px, py2 - r, 0, r, r, r, d, d, color);
            ctx.blit(RenderPipelines.GUI_TEXTURED, ring, px2 - r, py2 - r, r, r, r, r, d, d, color);
        }
        ctx.pose().popMatrix();
    }

    /**
     * An isosceles triangle in GUI units: its tip at ({@code cx}, {@code tipY}), its base {@code height} below the tip
     * when {@code up}, above it otherwise.
     */
    public static void triangle(GuiGraphicsExtractor ctx, float cx, float tipY, float halfWidth, float height, boolean up, int color) {
        if (color >>> 24 == 0) return;
        int s = MC.getWindow().getGuiScale();
        int w = Math.max(2, Math.round(halfWidth * 2 * s));
        int h = Math.max(1, Math.round(height * s));
        int x = Math.round(cx * s) - w / 2;
        int y = up ? Math.round(tipY * s) : Math.round(tipY * s) - h;

        ctx.pose().pushMatrix();
        ctx.pose().scale(1f / s, 1f / s);
        ctx.blit(RenderPipelines.GUI_TEXTURED, triangle(w, h, up), x, y, 0, 0, w, h, w, h, color);
        ctx.pose().popMatrix();
    }

    /** Whether a point of a shape's box, in 0..1 on both axes, is inside the shape. */
    public interface Mask {
        boolean inside(double u, double v);
    }

    /**
     * Any shape, anti-aliased: {@code mask} decides which points of the {@code w}x{@code h} box (GUI units) are
     * inside. {@code key} names the shape for the texture cache, so one key must always mean one mask.
     */
    public static void mask(GuiGraphicsExtractor ctx, String key, float x, float y, float w, float h, Mask mask, int color) {
        if (color >>> 24 == 0) return;
        int s = MC.getWindow().getGuiScale();
        int pw = Math.max(1, Math.round(w * s));
        int ph = Math.max(1, Math.round(h * s));
        Identifier texture = TEXTURES.computeIfAbsent("mask_" + key + "_" + pw + "_" + ph, name -> {
            NativeImage image = new NativeImage(pw, ph, false);
            for (int py = 0; py < ph; py++) {
                for (int px = 0; px < pw; px++) {
                    int inside = 0;
                    for (int sy = 0; sy < SUB; sy++) {
                        for (int sx = 0; sx < SUB; sx++) {
                            if (mask.inside((px + (sx + 0.5) / SUB) / pw, (py + (sy + 0.5) / SUB) / ph)) inside++;
                        }
                    }
                    image.setPixel(px, py, white(inside));
                }
            }
            return register(name, image);
        });
        ctx.pose().pushMatrix();
        ctx.pose().scale(1f / s, 1f / s);
        ctx.blit(RenderPipelines.GUI_TEXTURED, texture, Math.round(x * s), Math.round(y * s), 0, 0, pw, ph, pw, ph, color);
        ctx.pose().popMatrix();
    }

    /**
     * A whole disc in GUI units, centred on ({@code cx}, {@code cy}), drawn 1:1 in real pixels from one texture, so it
     * is round at any size and GUI scale. The diameter may be odd, unlike {@link #rounded}'s corners.
     */
    public static void disc(GuiGraphicsExtractor ctx, float cx, float cy, float radius, int color) {
        if (color >>> 24 == 0) return;
        int s = MC.getWindow().getGuiScale();
        int d = Math.max(1, Math.round(radius * 2 * s));
        int x = Math.round(cx * s - d / 2f);
        int y = Math.round(cy * s - d / 2f);

        ctx.pose().pushMatrix();
        ctx.pose().scale(1f / s, 1f / s);
        ctx.blit(RenderPipelines.GUI_TEXTURED, disc(d), x, y, 0, 0, d, d, d, d, color);
        ctx.pose().popMatrix();
    }

    private static Identifier circle(int r) {
        return disc(r * 2);
    }

    /** A {@code d}x{@code d} disc centred on the middle of the texture. */
    private static Identifier disc(int d) {
        return TEXTURES.computeIfAbsent("circle_" + d, name -> {
            NativeImage image = new NativeImage(d, d, false);
            for (int py = 0; py < d; py++) {
                for (int px = 0; px < d; px++) image.setPixel(px, py, white(discCoverage(d, px, py)));
            }
            return register(name, image);
        });
    }

    /** How many of the SUB² subsamples of pixel ({@code px}, {@code py}) fall in a disc of diameter {@code d}. */
    static int discCoverage(int d, int px, int py) {
        double r = d / 2.0;
        int inside = 0;
        for (int sy = 0; sy < SUB; sy++) {
            for (int sx = 0; sx < SUB; sx++) {
                double dx = px + (sx + 0.5) / SUB - r;
                double dy = py + (sy + 0.5) / SUB - r;
                if (dx * dx + dy * dy <= r * r) inside++;
            }
        }
        return inside;
    }

    private static Identifier ring(int r, int t) {
        return TEXTURES.computeIfAbsent("ring_" + r + "_" + t, name -> {
            int d = r * 2;
            double inner = r - t;
            NativeImage image = new NativeImage(d, d, false);
            for (int py = 0; py < d; py++) {
                for (int px = 0; px < d; px++) {
                    int inside = 0;
                    for (int sy = 0; sy < SUB; sy++) {
                        for (int sx = 0; sx < SUB; sx++) {
                            double dx = px + (sx + 0.5) / SUB - r;
                            double dy = py + (sy + 0.5) / SUB - r;
                            double dist = dx * dx + dy * dy;
                            if (dist <= (double) r * r && dist >= inner * inner) inside++;
                        }
                    }
                    image.setPixel(px, py, white(inside));
                }
            }
            return register(name, image);
        });
    }

    private static Identifier triangle(int w, int h, boolean up) {
        return TEXTURES.computeIfAbsent("triangle_" + w + "_" + h + (up ? "_up" : "_down"), name -> {
            NativeImage image = new NativeImage(w, h, false);
            for (int py = 0; py < h; py++) {
                for (int px = 0; px < w; px++) {
                    int inside = 0;
                    for (int sy = 0; sy < SUB; sy++) {
                        for (int sx = 0; sx < SUB; sx++) {
                            double fx = px + (sx + 0.5) / SUB;
                            double fy = py + (sy + 0.5) / SUB;
                            double fromTip = up ? fy : h - fy;
                            if (Math.abs(fx - w / 2.0) <= fromTip / h * (w / 2.0)) inside++;
                        }
                    }
                    image.setPixel(px, py, white(inside));
                }
            }
            return register(name, image);
        });
    }

    /** White at the coverage of {@code inside} out of SUB² subsamples; the draw color tints it. */
    private static int white(int inside) {
        int alpha = Math.round(inside * 255f / (SUB * SUB));
        return alpha << 24 | 0xFFFFFF;
    }

    private static Identifier register(String name, NativeImage image) {
        String cleanName = name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
        Identifier id = Identifier.fromNamespaceAndPath(EntryPoint.MOD_ID, "shape/" + cleanName);
        MC.getTextureManager().register(id, new DynamicTexture(() -> "vanita shape " + cleanName, image));
        return id;
    }
}
