package vanita.client.impl.gui.spotify;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.management.Manager;
import vanita.client.impl.util.render.Marquee;
import vanita.client.impl.util.render.Shapes;

/** Small drawing pieces shared by the Spotify page, the toast and the HUD player. */
public final class SpotifyDraw {

    private SpotifyDraw() {
    }

    // The icons, in a 0..1 box: convex polygons grown by a radius, which rounds their corners.
    private static final double[] PLAY = {0.22, 0.13, 0.22, 0.87, 0.86, 0.5};
    private static final double[] PAUSE_LEFT = {0.22, 0.12, 0.36, 0.12, 0.36, 0.88, 0.22, 0.88};
    private static final double[] PAUSE_RIGHT = {0.64, 0.12, 0.78, 0.12, 0.78, 0.88, 0.64, 0.88};
    private static final double[] SKIP = {0.12, 0.15, 0.12, 0.85, 0.68, 0.5};
    private static final double[] SKIP_BAR = {0.82, 0.14, 0.86, 0.14, 0.86, 0.86, 0.82, 0.86};
    private static final double[] SHUFFLE_TIP_UP = {0.78, 0.08, 0.98, 0.25, 0.78, 0.42};
    private static final double[] SHUFFLE_TIP_DOWN = {0.78, 0.58, 0.98, 0.75, 0.78, 0.92};
    private static final double[] REPEAT_TIP_RIGHT = {0.66, 0.08, 0.9, 0.27, 0.66, 0.46};
    private static final double[] REPEAT_TIP_LEFT = {0.34, 0.54, 0.34, 0.92, 0.1, 0.73};
    private static final double[] SPEAKER_BOX = {0.08, 0.36, 0.28, 0.36, 0.28, 0.64, 0.08, 0.64};
    private static final double[] SPEAKER_CONE = {0.28, 0.36, 0.52, 0.14, 0.52, 0.86, 0.28, 0.64};
    // Strokes, as x, y pairs joined one after another.
    private static final double[] SHUFFLE_DOWN = {0.04, 0.25, 0.3, 0.25, 0.62, 0.75, 0.82, 0.75};
    private static final double[] SHUFFLE_UP = {0.04, 0.75, 0.3, 0.75, 0.62, 0.25, 0.82, 0.25};
    private static final double[] REPEAT_TOP = {0.1, 0.56, 0.1, 0.42, 0.25, 0.27, 0.7, 0.27};
    private static final double[] REPEAT_BOTTOM = {0.9, 0.44, 0.9, 0.58, 0.75, 0.73, 0.3, 0.73};
    private static final double STROKE = 0.05;

    /** A triangle pointing right, inside a {@code size}×{@code size} box. */
    public static void play(GuiGraphicsExtractor g, float x, float y, float size, int color) {
        Shapes.mask(g, "play", x, y, size, size, (u, v) -> grown(u, v, 0.08, PLAY), color);
    }

    /** A triangle pointing left. */
    public static void back(GuiGraphicsExtractor g, float x, float y, float size, int color) {
        Shapes.mask(g, "back", x, y, size, size, (u, v) -> grown(1 - u, v, 0.08, PLAY), color);
    }

    public static void pause(GuiGraphicsExtractor g, float x, float y, float size, int color) {
        Shapes.mask(g, "pause", x, y, size, size, (u, v) -> grown(u, v, 0.06, PAUSE_LEFT) || grown(u, v, 0.06, PAUSE_RIGHT), color);
    }

    public static void next(GuiGraphicsExtractor g, float x, float y, float size, int color) {
        Shapes.mask(g, "next", x, y, size, size, (u, v) -> skip(u, v), color);
    }

    public static void previous(GuiGraphicsExtractor g, float x, float y, float size, int color) {
        Shapes.mask(g, "previous", x, y, size, size, (u, v) -> skip(1 - u, v), color);
    }

    /** Two lines crossing, each ending in an arrow. */
    public static void shuffle(GuiGraphicsExtractor g, float x, float y, float size, int color) {
        Shapes.mask(g, "shuffle", x, y, size, size, (u, v) -> stroke(u, v, STROKE, SHUFFLE_DOWN) || stroke(u, v, STROKE, SHUFFLE_UP)
                || grown(u, v, 0.02, SHUFFLE_TIP_UP) || grown(u, v, 0.02, SHUFFLE_TIP_DOWN), color);
    }

    /** A loop of two arrows. */
    public static void repeat(GuiGraphicsExtractor g, float x, float y, float size, int color) {
        Shapes.mask(g, "repeat", x, y, size, size, (u, v) -> stroke(u, v, STROKE, REPEAT_TOP) || stroke(u, v, STROKE, REPEAT_BOTTOM)
                || grown(u, v, 0.02, REPEAT_TIP_RIGHT) || grown(u, v, 0.02, REPEAT_TIP_LEFT), color);
    }

    /** A speaker with a sound wave. */
    public static void volume(GuiGraphicsExtractor g, float x, float y, float size, int color) {
        Shapes.mask(g, "volume", x, y, size, size, (u, v) -> {
            if (grown(u, v, 0.02, SPEAKER_BOX) || grown(u, v, 0.02, SPEAKER_CONE)) return true;
            double distance = Math.hypot(u - 0.52, v - 0.5);
            return u > 0.6 && distance > 0.24 && distance < 0.34;
        }, color);
    }

    public static void plus(GuiGraphicsExtractor g, float x, float y, float size, int color) {
        Shapes.mask(g, "plus", x, y, size, size, (u, v) -> segment(u, v, 0.5, 0.1, 0.5, 0.9) < 0.1 || segment(u, v, 0.1, 0.5, 0.9, 0.5) < 0.1, color);
    }

    /** A magnifying glass. */
    public static void search(GuiGraphicsExtractor g, float x, float y, float size, int color) {
        Shapes.mask(g, "search", x, y, size, size, (u, v) -> {
            double distance = Math.hypot(u - 0.42, v - 0.42);
            return distance > 0.24 && distance < 0.36 || segment(u, v, 0.66, 0.66, 0.9, 0.9) < 0.07;
        }, color);
    }

    private static boolean skip(double u, double v) {
        return grown(u, v, 0.07, SKIP) || grown(u, v, 0.06, SKIP_BAR);
    }

    /**
     * Whether ({@code u}, {@code v}) is within {@code radius} of the convex polygon {@code xy} (x, y pairs, going
     * one way round).
     */
    public static boolean grown(double u, double v, double radius, double[] xy) {
        int n = xy.length / 2;
        boolean inside = true;
        double nearest = Double.MAX_VALUE;
        double turn = 0;
        for (int i = 0; i < n; i++) {
            double ax = xy[2 * i], ay = xy[2 * i + 1];
            double bx = xy[(2 * i + 2) % xy.length], by = xy[(2 * i + 3) % xy.length];
            double cross = (bx - ax) * (v - ay) - (by - ay) * (u - ax);
            if (turn == 0) turn = Math.signum(cross);
            else if (cross != 0 && Math.signum(cross) != turn) inside = false;
            double ex = bx - ax, ey = by - ay;
            double t = Math.max(0, Math.min(1, ((u - ax) * ex + (v - ay) * ey) / (ex * ex + ey * ey)));
            double dx = u - (ax + t * ex), dy = v - (ay + t * ey);
            nearest = Math.min(nearest, dx * dx + dy * dy);
        }
        return inside || nearest <= radius * radius;
    }

    /** Whether ({@code u}, {@code v}) is within {@code radius} of the line through the points {@code xy}. */
    private static boolean stroke(double u, double v, double radius, double[] xy) {
        for (int i = 0; i + 3 < xy.length; i += 2) {
            if (segment(u, v, xy[i], xy[i + 1], xy[i + 2], xy[i + 3]) < radius) return true;
        }
        return false;
    }

    /** How far ({@code u}, {@code v}) is from the segment a-b. */
    private static double segment(double u, double v, double ax, double ay, double bx, double by) {
        double ex = bx - ax, ey = by - ay;
        double t = Math.max(0, Math.min(1, ((u - ax) * ex + (v - ay) * ey) / (ex * ex + ey * ey)));
        return Math.hypot(u - (ax + t * ex), v - (ay + t * ey));
    }

    /** {@code text}, cut with "..." to fit {@code maxWidth}. */
    public static String fit(String text, float maxWidth) {
        return Marquee.fit(text, maxWidth);
    }

    /** {@code m:ss}. */
    public static String time(int ms) {
        int seconds = Math.max(0, ms / 1000);
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }
}
