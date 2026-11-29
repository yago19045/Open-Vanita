package vanita.client.impl.spotify.meter;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.gui.spotify.SpotifyDraw;
import vanita.client.impl.gui.spotify.SpotifyLayout.Rect;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.Spotify;
import vanita.client.impl.spotify.CoverCache;
import vanita.client.impl.spotify.SpotifyJson.Track;

import java.awt.Color;

/** Draws the music meter: bars at the bottom, a waveform, bars round the cover, or a glow with the bass. */
public final class MeterRenderer {

    public enum Mode { Bars, Wave, Circle, Pulse }

    static final String HINT = "The meter cannot hear the PC's sound: set Input to Auto in the Spotify module";

    private MeterRenderer() {
    }

    /** The meter behind the Spotify page's cards; Circle goes round {@code cover}. */
    public static void page(GuiGraphicsExtractor g, Spotify s, Track track, int width, int height, Rect cover, int alpha) {
        if (!s.meter.get()) return;
        AudioCapture capture = AudioCapture.get();
        Spectrum.Frame frame = capture.frame(s.input.current(), s.bars.getInt(), s.sensitivity.getFloat(), s.smoothing.getFloat());
        if (capture.state() == AudioCapture.State.UNAVAILABLE) {
            String hint = SpotifyDraw.fit(HINT, width - 60);
            Manager.FONT.draw(g, hint, (width - Manager.FONT.width(hint)) / 2f, 4, argb(Math.round(alpha * 0.8f), 0xAAAAAA), true);
            return;
        }
        int a = Math.round(alpha * s.opacity.getFloat());
        int rgb = color(s, track);
        switch (s.mode.get()) {
            case Bars -> bars(g, frame.bands(), 0, height, width, height * 0.35f, rgb, a);
            case Wave -> wave(g, frame.wave(), 0, height / 2f, width, height * 0.25f * s.sensitivity.getFloat(), rgb, a);
            case Circle -> circle(g, frame.bands(), cover.x() + cover.w() / 2, cover.y() + cover.h() / 2, cover.w() / 2, rgb, a);
            case Pulse -> pulse(g, frame.bass(), width, height, rgb, a);
        }
    }

    /** Little bars behind the HUD player. */
    public static void mini(GuiGraphicsExtractor g, Spectrum.Frame frame, float x, float y, float w, float h, int rgb, int alpha) {
        bars(g, frame.bands(), x, y + h, w, h, rgb, alpha);
    }

    /** The meter colour as RGB: the fixed colour, the GUI accent, or the cover's colour made vivid. */
    public static int color(Spotify s, Track track) {
        return switch (s.colorMode.get()) {
            case Fixed -> s.color.get().getRGB() & 0xFFFFFF;
            case Theme -> themeColor();
            case Cover -> {
                int cover = track == null ? 0 : CoverCache.get().color(track.largeImage());
                yield cover != 0 ? vivid(cover) : themeColor();
            }
        };
    }

    static int themeColor() {
        Color accent = GUI.INSTANCE.theme.get();
        return accent.getRGB() & 0xFFFFFF;
    }

    /** An average colour is muddy: keep its hue, push saturation and brightness up. */
    static int vivid(int rgb) {
        float[] hsb = Color.RGBtoHSB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, null);
        return Color.HSBtoRGB(hsb[0], Math.max(hsb[1], 0.55f), Math.max(hsb[2], 0.85f)) & 0xFFFFFF;
    }

    static void bars(GuiGraphicsExtractor g, float[] bands, float x, float bottom, float width, float maxHeight, int rgb, int a) {
        int n = bands.length;
        if (n == 0 || a <= 0) return;
        float step = width / n;
        int barW = Math.max(1, Math.round(step) - 1);
        for (int i = 0; i < n; i++) {
            float h = bands[i] * maxHeight;
            if (h < 1) continue;
            int left = Math.round(x + i * step);
            g.fillGradient(left, Math.round(bottom - h), left + barW, Math.round(bottom), argb(a / 3, rgb), argb(a, rgb));
        }
    }

    static void wave(GuiGraphicsExtractor g, float[] wave, float x, float middle, float width, float amplitude, int rgb, int a) {
        int n = wave.length;
        if (n < 2 || a <= 0) return;
        int color = argb(a, rgb);
        float previous = middle - clamp(wave[0]) * amplitude;
        for (int i = 1; i < n; i++) {
            float y = middle - clamp(wave[i]) * amplitude;
            int x1 = Math.round(x + (i - 1) * width / (n - 1));
            int x2 = Math.max(x1 + 1, Math.round(x + i * width / (n - 1)));
            g.fill(x1, Math.round(Math.min(previous, y)) - 1, x2, Math.round(Math.max(previous, y)) + 1, color);
            previous = y;
        }
    }

    static void circle(GuiGraphicsExtractor g, float[] bands, float cx, float cy, float radius, int rgb, int a) {
        int n = bands.length;
        if (n == 0 || a <= 0) return;
        int color = argb(a, rgb);
        int start = Math.round(radius + 4);
        for (int i = 0; i < n; i++) {
            int length = Math.round(2 + bands[i] * radius * 0.6f);
            g.pose().pushMatrix();
            g.pose().translate(cx, cy);
            g.pose().rotate((float) (i * 2 * Math.PI / n - Math.PI / 2));
            g.fill(start, -1, start + length, 1, color);
            g.pose().popMatrix();
        }
    }

    static void pulse(GuiGraphicsExtractor g, float bass, int width, int height, int rgb, int a) {
        int glow = Math.round(a * bass);
        if (glow <= 0) return;
        g.fillGradient(0, height / 2, width, height, argb(0, rgb), argb(glow, rgb));
        g.fillGradient(0, 0, width, height / 3, argb(glow / 2, rgb), argb(0, rgb));
    }

    private static float clamp(float v) {
        return Math.max(-1f, Math.min(1f, v));
    }

    static int argb(int a, int rgb) {
        return Math.max(0, Math.min(255, a)) << 24 | (rgb & 0xFFFFFF);
    }
}
