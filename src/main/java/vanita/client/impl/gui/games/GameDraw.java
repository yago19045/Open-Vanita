package vanita.client.impl.gui.games;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.util.render.Shapes;

import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Drawing for the games page in the GUI's look, in its accent colour. Buttons drawn this frame are what a click hits.
 */
public final class GameDraw {

    public record Box(float x, float y, float w, float h) {

        public float right() {
            return x + w;
        }

        public float bottom() {
            return y + h;
        }

        public boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }

        public Box inset(float by) {
            return new Box(x + by, y + by, w - 2 * by, h - 2 * by);
        }

        /** The biggest box of {@code aspect} (width / height) centred in this one. */
        public Box fit(float aspect) {
            float fw = Math.min(w, h * aspect);
            float fh = fw / aspect;
            return new Box(x + (w - fw) / 2, y + (h - fh) / 2, fw, fh);
        }
    }

    private record Hit(Box box, Runnable action) {
    }

    private final List<Hit> hits = new ArrayList<>();
    private GuiGraphicsExtractor g;
    private int alpha;
    private int mouseX;
    private int mouseY;
    /** Drawing a game's miniature on the menu: no hover, no buttons. */
    private boolean preview;

    void begin(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int alpha) {
        g = graphics;
        this.alpha = alpha;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        hits.clear();
    }

    /** Runs the button under the mouse, if any; true when one was hit. */
    boolean click(double x, double y) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (!hit.box().contains(x, y)) continue;
            hit.action().run();
            return true;
        }
        return false;
    }

    public GuiGraphicsExtractor graphics() {
        return g;
    }

    public boolean hover(Box box) {
        return !preview && box.contains(mouseX, mouseY);
    }

    public boolean preview() {
        return preview;
    }

    /**
     * What follows draws as a miniature: a game laid out for a {@code full}-sized area, shrunk into {@code target}
     * and clipped to it, with the mouse kept out of it.
     */
    void beginPreview(Box target, Box full) {
        preview = true;
        float scale = Math.min(target.w() / full.w(), target.h() / full.h());
        g.enableScissor(Math.round(target.x()), Math.round(target.y()), Math.round(target.right()), Math.round(target.bottom()));
        g.pose().pushMatrix();
        g.pose().translate(target.x() + (target.w() - full.w() * scale) / 2, target.y() + (target.h() - full.h() * scale) / 2);
        g.pose().scale(scale, scale);
    }

    void endPreview() {
        g.pose().popMatrix();
        g.disableScissor();
        preview = false;
    }

    /** {@code rgb} at {@code opacity} (0-255) times the page's fade. */
    public int argb(int rgb, int opacity) {
        return (opacity * alpha / 255) << 24 | (rgb & 0xFFFFFF);
    }

    public int accent() {
        return GUI.INSTANCE.theme.get().getRGB() & 0xFFFFFF;
    }

    public int text() {
        return argb(0xFFFFFF, 255);
    }

    public int muted() {
        return argb(0xAAAAAA, 255);
    }

    /** Far off the screen in a miniature, so nothing in it follows the mouse. */
    public int mouseX() {
        return preview ? -100_000 : mouseX;
    }

    public int mouseY() {
        return preview ? -100_000 : mouseY;
    }

    /** A rectangle placed to the real pixel, not the GUI unit, so small game pieces keep their shape. */
    public void rect(float x, float y, float x2, float y2, int color) {
        int s = MC.getWindow().getGuiScale();
        g.pose().pushMatrix();
        g.pose().scale(1f / s, 1f / s);
        g.fill(Math.round(x * s), Math.round(y * s), Math.round(x2 * s), Math.round(y2 * s), color);
        g.pose().popMatrix();
    }

    /** A straight bar { thickness} wide from one point to another, at any angle. */
    public void line(float x1, float y1, float x2, float y2, float thickness, int color) {
        float length = (float) Math.hypot(x2 - x1, y2 - y1);
        if (length <= 0) return;
        int s = MC.getWindow().getGuiScale();
        int half = Math.max(1, Math.round(thickness * s / 2));
        g.pose().pushMatrix();
        g.pose().translate(x1, y1);
        g.pose().rotate((float) Math.atan2(y2 - y1, x2 - x1));
        g.pose().scale(1f / s, 1f / s);
        g.fill(0, -half, Math.round(length * s), half, color);
        g.pose().popMatrix();
    }

    public void circle(float cx, float cy, float r, int color) {
        round(cx - r, cy - r, cx + r, cy + r, r, color);
    }

    public void round(float x, float y, float x2, float y2, float radius, int color) {
        Shapes.rounded(g, x, y, x2, y2, radius, color);
    }

    public void outline(Box b, int color) {
        rect(b.x(), b.y(), b.right(), b.y() + 1, color);
        rect(b.x(), b.bottom() - 1, b.right(), b.bottom(), color);
        rect(b.x(), b.y() + 1, b.x() + 1, b.bottom() - 1, color);
        rect(b.right() - 1, b.y() + 1, b.right(), b.bottom() - 1, color);
    }

    public void card(Box b) {
        rect(b.x(), b.y(), b.right(), b.bottom(), argb(0x000000, 110));
        outline(b, argb(accent(), 255));
    }

    public void button(Box b, String label, boolean active, Runnable action) {
        boolean hover = hover(b);
        rect(b.x(), b.y(), b.right(), b.bottom(), active ? argb(accent(), hover ? 255 : 200) : argb(0x000000, hover ? 200 : 140));
        outline(b, argb(accent(), hover ? 255 : 150));

        centered(label, b.x() + b.w() / 2, b.y() + (b.h() - fontH()) / 2f + 1, text());
        hit(b, action);
    }

    public void hit(Box b, Runnable action) {
        if (!preview) hits.add(new Hit(b, action));
    }

    public void write(String s, float x, float y, int color) {
        Manager.FONT.draw(g, s, x, y, color, true);
    }

    public void centered(String s, float x, float y, int color) {
        Manager.FONT.centered(g, s, x, y, color, true);
    }

    public int width(String s) {
        return Manager.FONT.width(s);
    }

    public int fontH() {
        return Manager.FONT.height();
    }

    /** A dark veil over {@code b} with a line or two of text in the middle, for pauses and game overs. */
    public void banner(Box b, String title, String hint) {
        rect(b.x(), b.y(), b.right(), b.bottom(), argb(0x000000, 150));
        float cy = b.y() + b.h() / 2;
        centered(title, b.x() + b.w() / 2, cy - fontH() - 1, argb(accent(), 255));
        if (hint != null) centered(hint, b.x() + b.w() / 2, cy + 2, muted());
    }
}
