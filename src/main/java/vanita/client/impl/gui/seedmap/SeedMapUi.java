package vanita.client.impl.gui.seedmap;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.gui.TextField;
import vanita.client.impl.gui.spotify.SpotifyDraw;
import vanita.client.impl.gui.spotify.SpotifyLayout.Rect;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.util.render.Marquee;
import vanita.client.impl.util.render.RenderUtil;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * The SeedMap page's drawing pieces in the GUI's look (like the Spotify page), and the clickable
 * areas recorded while drawing, so a click always lands on what was on screen.
 */
public final class SeedMapUi {

    private record Hit(float x, float y, float w, float h, Runnable action) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private final List<Hit> hits = new ArrayList<>();
    private int alpha;
    private int mouseX;
    private int mouseY;
    /** While a scrolled list draws: hits and hover only inside it. */
    private Rect clip;
    private TextField focused;
    /** Whether the focused field was drawn this frame. */
    private boolean focusedDrawn;

    /** Starts a frame. */
    public void begin(int mouseX, int mouseY, int alpha) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.alpha = alpha;
        hits.clear();
        clip = null;
        focusedDrawn = false;
    }

    /** Ends a frame: a focused field that is no longer drawn (the seed field after leaving a server) lets go. */
    public void end() {
        if (!focusedDrawn) focused = null;
    }

    public TextField focused() {
        return focused;
    }

    public void focus(TextField field) {
        focused = field;
    }

    public void clip(Rect area) {
        clip = area;
    }

    /** Runs the topmost area under ({@code x}, {@code y}); false when there is none. */
    public boolean click(double x, double y) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (!hit.contains(x, y)) continue;
            hit.action().run();
            return true;
        }
        return false;
    }

    public void card(GuiGraphicsExtractor g, float x, float y, float w, float h) {
        RenderUtil.rect(g, x, y, x + w, y + h, argb(0x000000, 110));
        outline(g, x, y, w, h, argb(accent(), 255));
    }

    public void outline(GuiGraphicsExtractor g, float x, float y, float w, float h, int color) {
        RenderUtil.rect(g, x, y, x + w, y + 1, color);
        RenderUtil.rect(g, x, y + h - 1, x + w, y + h, color);
        RenderUtil.rect(g, x, y + 1, x + 1, y + h - 1, color);
        RenderUtil.rect(g, x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    public void button(GuiGraphicsExtractor g, float x, float y, float w, float h, String label, boolean active, Runnable action) {
        boolean hover = inside(x, y, w, h);
        RenderUtil.rect(g, x, y, x + w, y + h, active ? argb(accent(), hover ? 255 : 200) : argb(0x000000, hover ? 200 : 140));
        outline(g, x, y, w, h, argb(accent(), hover ? 255 : 150));

        String shown = SpotifyDraw.fit(label, w - 4);
        write(g, shown, x + (w - width(shown)) / 2f, y + (h - fontH()) / 2f + 1, text(active));
        hit(x, y, w, h, action);
    }

    public void row(GuiGraphicsExtractor g, float x, float y, float w, float h, boolean selected, Runnable action) {
        boolean hover = inside(x, y, w, h);
        if (hover || selected) RenderUtil.rect(g, x, y, x + w, y + h, argb(selected ? accent() : 0xFFFFFF, hover ? 40 : 25));
        hit(x, y, w, h, action);
    }

    public void field(GuiGraphicsExtractor g, TextField field, float x, float y, float w, float h, String placeholder) {
        boolean active = focused == field;
        if (active) focusedDrawn = true;
        RenderUtil.rect(g, x, y, x + w, y + h, argb(0x000000, 170));
        outline(g, x, y, w, h, active ? argb(accent(), 255) : argb(0x808080, 200));

        float ty = y + (h - fontH()) / 2f + 1;
        String value = field.text();
        while (!value.isEmpty() && width(value + "_") > w - 8) value = value.substring(1);
        if (value.isEmpty() && !active) {
            write(g, SpotifyDraw.fit(placeholder, w - 8), x + 4, ty, muted());
        } else {
            boolean blink = active && System.currentTimeMillis() / 500 % 2 == 0;
            write(g, value + (blink ? "_" : ""), x + 4, ty, text(false));
        }
        hit(x, y, w, h, () -> focused = field);
    }

    /** A clickable area (cut to the list being drawn, if any). */
    public void hit(float x, float y, float w, float h, Runnable action) {
        if (clip != null) {
            float x2 = Math.min(x + w, clip.right());
            float y2 = Math.min(y + h, clip.bottom());
            x = Math.max(x, clip.x());
            y = Math.max(y, clip.y());
            if (x2 <= x || y2 <= y) return;
            w = x2 - x;
            h = y2 - y;
        }
        hits.add(new Hit(x, y, w, h, action));
    }

    public boolean inside(float x, float y, float w, float h) {
        if (clip != null && !clip.contains(mouseX, mouseY)) return false;
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    public void write(GuiGraphicsExtractor g, String s, float x, float y, int color) {
        Manager.FONT.draw(g, s, x, y, color, true);
    }

    public void centered(GuiGraphicsExtractor g, String s, float middle, float y, int color) {
        write(g, s, middle - width(s) / 2f, y, color);
    }

    /** {@code s} in {@code w} from {@code x}: too long, it scrolls while {@code moving}, otherwise it is cut with "...". */
    public void scroll(GuiGraphicsExtractor g, String s, float x, float y, float w, int color, boolean moving) {
        Marquee.draw(g, s, x, y, w, moving, (t, dx) -> write(g, t, dx, y, color));
    }

    public static int width(String s) {
        return Manager.FONT.width(s);
    }

    public static int fontH() {
        return Manager.FONT.height();
    }

    public int text(boolean strong) {
        return argb(0xFFFFFF, 255);
    }

    public int muted() {
        return argb(0xAAAAAA, 255);
    }

    public int accent() {
        Color color = GUI.INSTANCE.theme.get();
        return color.getRGB() & 0xFFFFFF;
    }

    /** {@code rgb} at {@code a}, faded with the GUI. */
    public int argb(int rgb, int a) {
        return Math.round(a * alpha / 255f) << 24 | (rgb & 0xFFFFFF);
    }
}
