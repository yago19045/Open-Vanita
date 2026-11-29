package vanita.client.impl.theme;

import java.awt.Color;

/**
 * How a colour setting varies the theme colour while a client theme is in use, so colours that tell things apart
 * (bedrock and obsidian holes, friends and enemies) stay apart. NONE is the theme colour itself.
 */
public enum Shade {
    NONE, COMPLEMENT, DARKER, DEEP, LIGHTER, MUTED, PALE, SHIFT, SHIFT_BACK;

    /** How far SHIFT and SHIFT_BACK turn the hue, as a fraction of the colour wheel. */
    private static final float SHIFT_HUE = 0.08f;

    /** {@code base} varied by this shade, with exactly {@code alpha} (clamped to 0..255). */
    public Color apply(Color base, int alpha) {
        float[] hsb = Color.RGBtoHSB(base.getRed(), base.getGreen(), base.getBlue(), null);
        int rgb = switch (this) {
            case NONE -> base.getRGB();
            case COMPLEMENT -> hsb(hsb[0] + 0.5f, hsb[1], hsb[2]);
            case DARKER -> hsb(hsb[0], hsb[1], hsb[2] * 0.6f);
            case DEEP -> hsb(hsb[0], hsb[1] * 0.6f, hsb[2] * 0.25f);
            case LIGHTER -> towardWhite(base, 0.4f);
            case MUTED -> hsb(hsb[0], hsb[1] * 0.35f, hsb[2] * 0.7f);
            case PALE -> towardWhite(base, 0.75f);
            case SHIFT -> hsb(hsb[0] + SHIFT_HUE, hsb[1], hsb[2]);
            case SHIFT_BACK -> hsb(hsb[0] - SHIFT_HUE, hsb[1], hsb[2]);
        };
        int a = Math.max(0, Math.min(255, alpha));
        return new Color((a << 24) | (rgb & 0xFFFFFF), true);
    }

    private static int hsb(float hue, float saturation, float brightness) {
        return Color.HSBtoRGB(hue, Math.max(0f, Math.min(1f, saturation)), Math.max(0f, Math.min(1f, brightness)));
    }

    private static int towardWhite(Color c, float t) {
        int r = Math.round(c.getRed() + (255 - c.getRed()) * t);
        int g = Math.round(c.getGreen() + (255 - c.getGreen()) * t);
        int b = Math.round(c.getBlue() + (255 - c.getBlue()) * t);
        return (r << 16) | (g << 8) | b;
    }
}
