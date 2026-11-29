package vanita.client.impl.util.render;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.management.Manager;

import java.util.HashMap;
import java.util.Map;

/**
 * Text too long for its box, shown like a marquee: it waits at the start, slides left until its end shows, waits,
 * slides back, and again. Each text keeps its own clock from when it shows up, so a new song starts from the start.
 */
public final class Marquee {

    public static final long PAUSE_MS = 1500;
    /** Slide speed, in GUI units per second. */
    public static final float SPEED = 30f;
    /** A text not drawn for this long starts over the next time it shows. */
    private static final long FORGET_MS = 500;

    /** Text to {start, last drawn}. */
    private static final Map<String, long[]> CLOCKS = new HashMap<>();

    private Marquee() {
    }

    /** Draws a string at its x; the y is the caller's. */
    @FunctionalInterface
    public interface Drawer {
        void draw(String text, float x);
    }

    /**
     * How far left the text is shifted {@code elapsedMs} into its loop, for a text {@code overflow} wider than its
     * box: 0 while it waits at the start, {@code overflow} while it waits at the end.
     */
    public static float offset(long elapsedMs, float overflow) {
        if (overflow <= 0f) return 0f;
        long travel = Math.max(1L, (long) Math.ceil(overflow / SPEED * 1000f));
        long t = Math.floorMod(elapsedMs, 2 * (PAUSE_MS + travel));
        if (t < PAUSE_MS) return 0f;
        t -= PAUSE_MS;
        if (t < travel) return overflow * t / travel;
        t -= travel;
        if (t < PAUSE_MS) return overflow;
        t -= PAUSE_MS;
        return overflow * (1f - (float) t / travel);
    }

    /** {@code text}, cut with "..." to fit {@code maxWidth}. */
    public static String fit(String text, float maxWidth) {
        if (text == null) return "";
        if (Manager.FONT.width(text) <= maxWidth) return text;
        String cut = text;
        while (!cut.isEmpty() && Manager.FONT.width(cut + "...") > maxWidth) cut = cut.substring(0, cut.length() - 1);
        return cut + "...";
    }

    /**
     * {@code text} in the box from {@code x} to {@code x + width}, {@code top} being the text's top. Fits: drawn as
     * is. Too long: scrolls while {@code moving}, otherwise cut with "..." and back at the start for the next time.
     */
    public static void draw(GuiGraphicsExtractor g, String text, float x, float top, float width, boolean moving, Drawer drawer) {
        if (text == null || text.isEmpty()) return;
        float overflow = Manager.FONT.width(text) - width;
        if (overflow <= 0f) {
            drawer.draw(text, x);
            return;
        }
        if (!moving || width <= 0f) {
            CLOCKS.remove(text);
            drawer.draw(fit(text, width), x);
            return;
        }
        float shift = offset(elapsed(text, System.currentTimeMillis()), overflow);
        g.enableScissor((int) Math.floor(x), (int) Math.floor(top - 2), (int) Math.ceil(x + width), (int) Math.ceil(top + Manager.FONT.height() + 2));
        drawer.draw(text, x - shift);
        g.disableScissor();
    }

    /** Like {@link #draw}, centred on {@code middle} when it fits; too long, it fills the box. */
    public static void centered(GuiGraphicsExtractor g, String text, float middle, float top, float width, boolean moving, Drawer drawer) {
        if (text == null) return;
        float textWidth = Manager.FONT.width(text);
        if (textWidth <= width) drawer.draw(text, middle - textWidth / 2f);
        else draw(g, text, middle - width / 2f, top, width, moving, drawer);
    }

    private static long elapsed(String text, long now) {
        if (CLOCKS.size() > 256) CLOCKS.values().removeIf(c -> now - c[1] > FORGET_MS);
        long[] clock = CLOCKS.get(text);
        if (clock == null || now - clock[1] > FORGET_MS) {
            clock = new long[]{now, now};
            CLOCKS.put(text, clock);
        }
        clock[1] = now;
        return now - clock[0];
    }
}
