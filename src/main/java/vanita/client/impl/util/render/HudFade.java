package vanita.client.impl.util.render;

import java.awt.Color;

/** Time and row based HUD colours, independent of the render thread. */
public final class HudFade {
    public enum Mode { None, Pulse, Rainbow, Raw }

    private HudFade() {}

    public static Color color(Mode mode, long time, int index, double offset, double speed,
                              boolean mix, int amount, Color... palette) {
        if (mode == Mode.None) return palette[0];
        double phase = time / 1000.0 * speed / 100.0 + index * offset / 360.0;
        phase -= Math.floor(phase);
        if (mode == Mode.Rainbow) return Color.getHSBColor((float) phase, 1f, 1f);
        if (mode == Mode.Pulse) return blend(palette[0], palette[1], (1 - Math.cos(phase * Math.PI * 2)) / 2);
        int count = Math.max(2, Math.min(amount, palette.length));
        double position = phase * count;
        int first = (int) position;
        return mix ? blend(palette[first], palette[(first + 1) % count], position - first) : palette[first];
    }

    private static Color blend(Color first, Color second, double fraction) {
        return new Color(channel(first.getRed(), second.getRed(), fraction),
                channel(first.getGreen(), second.getGreen(), fraction),
                channel(first.getBlue(), second.getBlue(), fraction),
                channel(first.getAlpha(), second.getAlpha(), fraction));
    }

    private static int channel(int first, int second, double fraction) {
        return (int) Math.round(first + (second - first) * fraction);
    }
}
