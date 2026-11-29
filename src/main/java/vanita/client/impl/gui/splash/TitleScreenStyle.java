package vanita.client.impl.gui.splash;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;
import org.joml.Matrix3x2fStack;
import vanita.client.impl.util.log.Log;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The title screen in the menu theme's colours: the theme's animated backdrop ({@link MenuBackdrops}) in place of the
 * panorama, the Vanita moon where the Minecraft logo was with a quiet glow, and glass buttons drawn pixel for pixel.
 * Render thread.
 */
public final class TitleScreenStyle {
    private static final String MOON = "/assets/vanita/textures/client/icon/icon.png";

    /** The glow is the moon's silhouette shrunk to this size (pixels) and blurred by this radius. */
    private static final int GLOW_SIZE = 64, GLOW_RADIUS = 6;
    private static final int STARS = 70;
    /** Past this many button textures (a new size per window size and GUI scale) the cache starts over. */
    private static final int SKIN_LIMIT = 48;
    /** How fast a button lights up under the mouse and dims after, in full changes per second. */
    private static final float HOVER_SPEED = 7f;

    /** Each fallback star: x and y as fractions of the screen, size, twinkle speed and phase. */
    private static final float[][] STAR_FIELD = new float[STARS][];

    private static Identifier moon, moonGlow;
    private static boolean failed;
    private static final Map<Long, Identifier> SKINS = new HashMap<>();
    /** How lit each button is, 0 to 1, and when that was last moved. */
    private static final Map<Object, float[]> HOVER = new WeakHashMap<>();

    static {
        Random random = new Random(0x7A11AL);
        for (int i = 0; i < STARS; i++) {
            STAR_FIELD[i] = new float[]{random.nextFloat(), random.nextFloat() * 0.85f,
                    random.nextFloat() < 0.15f ? 2f : 1f, 0.6f + random.nextFloat() * 1.8f, random.nextFloat() * 6.283f};
        }
    }

    private TitleScreenStyle() {}

    /** Where the moon sits and how big it is: centred above the buttons, which start at a quarter of the height plus 48. */
    record MoonBox(int cx, int cy, int size) {}

    static MoonBox moonBox(int height, int width) {
        int top = 6, bottom = height / 4 + 48 - 10;
        int size = Math.max(24, Math.min(96, bottom - top));
        return new MoonBox(width / 2, (top + bottom) / 2, size);
    }

    /** True for the screens drawn in this style; see {@link VanitaMenus#styled}. */
    public static boolean styled(Screen screen) {
        return VanitaMenus.styled(screen);
    }

    /** In place of the panorama: the theme's backdrop, or a plain starry gradient if its shader cannot run. */
    public static void background(GuiGraphicsExtractor graphics, int width, int height) {
        MoonBox box = moonBox(height, width);
        backdrop(graphics, width, height, box.cx(), box.cy(), box.size() / 2f);
    }

    /** The theme's backdrop with the sky glowing around a moon at ({@code moonCx}, {@code moonCy}), GUI units. */
    public static void backdrop(GuiGraphicsExtractor graphics, int width, int height, float moonCx, float moonCy, float moonR) {
        if (MenuBackdrops.draw(graphics, MenuThemeStore.active(), 0, 0, width, height, 1f, moonCx, moonCy, moonR, true)) return;
        MenuPalette p = MenuThemeStore.active().palette();
        graphics.fillGradient(0, 0, width, height, p.skyTop(), p.skyBottom());
        float t = Util.getMillis() / 1000f;
        for (float[] star : STAR_FIELD) {
            float twinkle = 0.55f + 0.45f * (float) Math.sin(t * star[3] + star[4]);
            int alpha = Math.round(255 * (star[2] > 1 ? 0.9f : 0.55f) * twinkle);
            int x = Math.round(star[0] * width), y = Math.round(star[1] * height), size = (int) star[2];
            graphics.fill(x, y, x + size, y + size, alpha << 24 | 0xC8D8FF);
        }
    }

    /** In place of the Minecraft logo: the moon with a quiet, slowly breathing glow. {@code fade} is the screen's fade-in. */
    public static void moon(GuiGraphicsExtractor graphics, int width, int height, float fade) {
        MoonBox box = moonBox(height, width);
        moonAt(graphics, box.cx(), box.cy(), box.size(), fade);
    }

    /** The moon, {@code size} GUI units across and centred on ({@code cx}, {@code cy}), with its quiet glow. */
    public static void moonAt(GuiGraphicsExtractor graphics, int cx, int cy, int size, float fade) {
        if (!load()) return;
        MoonBox box = new MoonBox(cx, cy, size);
        float pulse = 0.5f + 0.5f * (float) Math.sin(Util.getMillis() / 1000f * 1.2f);

        int margin = SplashImages.glowMargin(GLOW_RADIUS), glowPixels = GLOW_SIZE + 2 * margin;
        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(box.cx() - size / 2f, box.cy() - size / 2f);
        pose.scale(size / (float) GLOW_SIZE, size / (float) GLOW_SIZE);
        SplashTextures.blit(graphics, moonGlow, -margin, -margin, glowPixels, glowPixels,
                SplashTextures.color(fade * (0.22f + 0.10f * pulse), MenuThemeStore.active().palette().glow()));
        pose.popMatrix();

        SplashTextures.blit(graphics, moon, box.cx() - size / 2, box.cy() - size / 2, size, size, ARGB.white(fade));
    }

    /**
     * A title screen button, drawn in real pixels from a texture made for its exact size: dark glass with a soft
     * gradient, a fine border and a highlight along the top. Under the mouse it fades into a brighter version.
     */
    public static void button(GuiGraphicsExtractor graphics, Object button, int x, int y, int width, int height,
                              boolean hovered, boolean active, float alpha) {
        int s = MC.getWindow().getGuiScale();
        int w = width * s, h = height * s;
        if (w <= 0 || h <= 0) return;
        glass(graphics, x, y, width, height, active, alpha, lit(button, hovered && active));
    }

    /** The button glass over the GUI rectangle, lit by {@code lit} (0 to 1) towards its hover look. */
    static void glass(GuiGraphicsExtractor graphics, int x, int y, int width, int height, boolean active, float alpha, float lit) {
        skin(graphics, x, y, width, height, active ? Skin.REST : Skin.OFF, alpha);
        if (lit > 0.01f) skin(graphics, x, y, width, height, Skin.HOVER, alpha * lit);
    }

    /** One of the button looks, drawn in real pixels over the GUI rectangle, without the hover fade. */
    static void skin(GuiGraphicsExtractor graphics, int x, int y, int width, int height, Skin skin, float alpha) {
        int s = MC.getWindow().getGuiScale();
        int w = width * s, h = height * s;
        if (w <= 0 || h <= 0 || alpha <= 0f) return;
        Identifier texture = skin(w, h, s, skin);
        if (texture == null) return;
        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.scale(1f / s, 1f / s);
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x * s, y * s, 0, 0, w, h, w, h, ARGB.white(alpha));
        pose.popMatrix();
    }

    /** Moves the button's light towards on or off by the time since its last frame. */
    static float lit(Object button, boolean on) {
        long now = Util.getMillis();
        float[] state = HOVER.computeIfAbsent(button, b -> new float[]{on ? 1f : 0f, now});
        float dt = Math.min(0.1f, (now - (long) state[1]) / 1000f);
        state[0] = on ? Math.min(1f, state[0] + dt * HOVER_SPEED) : Math.max(0f, state[0] - dt * HOVER_SPEED);
        state[1] = now;
        // Ease in and out.
        float t = state[0];
        return t * t * (3f - 2f * t);
    }

    /** A button's state; its colours come from the theme's {@link MenuPalette}. */
    enum Skin {
        REST, HOVER, OFF;

        MenuPalette.Skin colors(MenuPalette palette) {
            return switch (this) {
                case REST -> palette.rest();
                case HOVER -> palette.hot();
                case OFF -> palette.off();
            };
        }
    }

    private static Identifier skin(int w, int h, int scale, Skin skin) {
        MenuTheme theme = MenuThemeStore.active();
        // The theme is part of the key: switching themes makes new textures instead of reusing the old colours.
        long key = ((long) w << 40) | ((long) h << 20) | ((long) scale << 8) | (long) theme.ordinal() << 2 | skin.ordinal();
        Identifier id = SKINS.get(key);
        if (id != null) return id;
        if (SKINS.size() >= SKIN_LIMIT) {
            SKINS.values().forEach(SplashTextures::release);
            SKINS.clear();
        }
        try {
            id = SplashTextures.register("title/button_" + Long.toHexString(key), image(buttonPixels(w, h, scale, skin.colors(theme.palette())), w, h));
            SKINS.put(key, id);
            return id;
        } catch (Throwable t) {
            Log.error("Title button texture failed: {}", t.toString());
            return null;
        }
    }

    private static NativeImage image(int[] argb, int w, int h) {
        return SplashTextures.image(argb, w, h);
    }

    /**
     * The button's pixels: a rounded rectangle measured by its distance to the edge, so every edge and corner is
     * anti-aliased at the real resolution. Radius 3 GUI units, border about half a GUI unit (one pixel at least).
     */
    static int[] buttonPixels(int w, int h, int scale, MenuPalette.Skin skin) {
        int[] out = new int[w * h];
        float radius = Math.min(3f * scale, h / 2f);
        float border = Math.max(1f, scale * 0.5f);
        float halfW = w / 2f, halfH = h / 2f;
        for (int y = 0; y < h; y++) {
            float fy = y + 0.5f;
            float v = fy / h;
            int fill = lerpColor(skin.top(), skin.bottom(), v);
            for (int x = 0; x < w; x++) {
                float fx = x + 0.5f;
                // Signed distance to the rounded rectangle's edge: negative inside.
                float qx = Math.abs(fx - halfW) - (halfW - radius);
                float qy = Math.abs(fy - halfH) - (halfH - radius);
                float outside = (float) Math.hypot(Math.max(qx, 0), Math.max(qy, 0));
                float d = outside + Math.min(Math.max(qx, qy), 0) - radius;
                float coverage = clamp01(0.5f - d);
                if (coverage <= 0f) continue;
                // 1 on the border ring, fading to 0 just inside it.
                float ring = clamp01(1f - (-d - border + 0.5f));
                int color = lerpColor(fill, skin.border(), ring);
                // A thin light along the top, just inside the border.
                float fromTop = fy - border;
                if (fromTop > 0 && fromTop < scale * 1.2f && ring < 1f) {
                    float k = (1f - fromTop / (scale * 1.2f)) * (1f - ring);
                    color = over(color, skin.highlight(), k);
                }
                int a = Math.round((color >>> 24) * coverage);
                out[y * w + x] = a << 24 | (color & 0xFFFFFF);
            }
        }
        return out;
    }

    private static float clamp01(float v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    static int lerpColor(int a, int b, float t) {
        t = clamp01(t);
        int aa = a >>> 24, ar = a >> 16 & 0xFF, ag = a >> 8 & 0xFF, ab = a & 0xFF;
        int ba = b >>> 24, br = b >> 16 & 0xFF, bg = b >> 8 & 0xFF, bb = b & 0xFF;
        return Math.round(aa + (ba - aa) * t) << 24 | Math.round(ar + (br - ar) * t) << 16
                | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
    }

    /** {@code top}'s colour laid over {@code base} at its alpha times {@code k}; the base keeps its alpha. */
    private static int over(int base, int top, float k) {
        float t = (top >>> 24) / 255f * clamp01(k);
        int mixed = lerpColor(base, top, t);
        return (base & 0xFF000000) | (mixed & 0xFFFFFF);
    }

    /** The moon and its glow on the GPU; read from the jar on first use. */
    private static boolean load() {
        if (moon != null) return true;
        if (failed) return false;
        try (InputStream in = TitleScreenStyle.class.getResourceAsStream(MOON)) {
            if (in == null) throw new IllegalStateException("missing " + MOON);
            BufferedImage image = ImageIO.read(in);
            int w = image.getWidth(), h = image.getHeight();
            int[] argb = image.getRGB(0, 0, w, h, null, 0, w);
            SplashImages.Mask silhouette = SplashImages.downsample(argb, w, h, GLOW_SIZE);
            moonGlow = SplashTextures.register("title/moon_glow", SplashTextures.image(SplashImages.glow(silhouette, GLOW_RADIUS)));
            moon = SplashTextures.register("title/moon", SplashTextures.image(argb, w, h));
            return true;
        } catch (Throwable t) {
            // Throwable: the title screen must come up even if the moon does not.
            failed = true;
            Log.error("Vanita title moon could not be loaded: {}", t.toString());
            return false;
        }
    }
}
