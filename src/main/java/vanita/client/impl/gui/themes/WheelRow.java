package vanita.client.impl.gui.themes;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2fStack;
import vanita.client.impl.management.Manager;
import vanita.client.impl.util.render.Shapes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * One wheel of cards on the Themes page, under a heading. The middle card is in focus; clicking it (or Enter)
 * applies it. Scroll over the cards, the arrow keys, dragging or clicking a side card turns the wheel. Render thread.
 */
abstract class WheelRow {
    static final int CARD_W = 240, CARD_H = 150, HEADING_H = 16;
    /** How long the card flashes after it is applied, in ms. */
    private static final long FLASH_MS = 250;
    /** Past this many GUI units a press is a drag, not a click. */
    private static final float DRAG_SLOP = 3f;

    private final ThemeWheel wheel;
    private long lastFrame;
    private boolean pressed, dragged;
    private double pressX, lastX;
    private long flashAt;
    protected int screenW;

    WheelRow(int count, int selected) {
        wheel = new ThemeWheel(count, selected);
    }

    abstract String heading();
    abstract int count();
    abstract String name(int i);
    abstract String description(int i);
    abstract boolean inUse(int i);
    /** Card {@code i}'s colour: the "In use" badge, the focused dot and the edge of the card in use. */
    abstract int accent(int i);
    abstract void apply(int i);
    /** Draws card {@code i}'s face in card space, 0..CARD_W by 0..CARD_H. */
    abstract void face(GuiGraphicsExtractor g, int i, boolean middle, float alpha);

    /** The row's height, heading to the dots under the cards. */
    int height() {
        return HEADING_H + CARD_H + 82;
    }

    final int cardTop(int top) {
        return top + HEADING_H;
    }

    void render(GuiGraphicsExtractor g, int top, int mouseX, int mouseY, float a) {
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0f : Math.min(0.1f, (now - lastFrame) / 1.0e9f);
        lastFrame = now;
        screenW = g.guiWidth();
        if (pressed) {
            if (Math.abs(mouseX - pressX) > DRAG_SLOP) dragged = true;
            if (dragged) wheel.dragBy((float) -(mouseX - lastX) / CARD_W);
            lastX = mouseX;
        } else {
            wheel.update(dt);
        }
        if (a <= 0.01f) return;

        String heading = heading();
        Manager.FONT.draw(g, heading, (screenW - Manager.FONT.width(heading)) / 2f, top + 2, fade(0xFFB8BECC, a), true);
        int cardTop = cardTop(top);

        // Furthest cards first, so the middle one is drawn over its neighbours.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < count(); i++) if (Math.abs(wheel.offset(i)) <= 2.2f) order.add(i);
        order.sort(Comparator.comparingDouble(i -> -Math.abs(wheel.offset(i))));
        for (int i : order) card(g, i, wheel.offset(i), cardTop, a);

        int focus = wheel.centre();
        int textTop = cardTop + CARD_H + 14;
        Matrix3x2fStack pose = g.pose();
        String name = name(focus);
        pose.pushMatrix();
        pose.translate(screenW / 2f, textTop);
        pose.scale(2f, 2f);
        Manager.FONT.draw(g, name, -Manager.FONT.width(name) / 2f, 0, fade(0xFFFFFFFF, a), true);
        pose.popMatrix();
        String description = description(focus);
        Manager.FONT.draw(g, description, (screenW - Manager.FONT.width(description)) / 2f, textTop + 22, fade(0xFFB8BECC, a), true);

        boolean inUse = inUse(focus);
        int accent = accent(focus);
        String badge = inUse ? "In use" : "Click to apply";
        float bw = Manager.FONT.width(badge) + 14, bx = (screenW - bw) / 2f, by = textTop + 36;
        if (inUse) {
            Shapes.rounded(g, bx, by, bx + bw, by + 14, 7, fade(accent & 0x00FFFFFF | 0x50000000, a));
            Shapes.roundedOutline(g, bx, by, bx + bw, by + 14, 7, fade(accent, a));
        } else {
            Shapes.roundedOutline(g, bx, by, bx + bw, by + 14, 7, fade(0x60FFFFFF, a));
        }
        Manager.FONT.draw(g, badge, bx + 7, by + 3, fade(inUse ? 0xFFFFFFFF : 0xFFB8BECC, a), false);

        // Dots under it: one per card, the focused one long.
        float dotsW = count() * 10 + 8, dx = (screenW - dotsW) / 2f, dy = by + 24;
        for (int i = 0; i < count(); i++) {
            boolean on = i == focus;
            float w = on ? 14 : 4;
            Shapes.rounded(g, dx, dy, dx + w, dy + 4, 2, fade(on ? accent : 0x60FFFFFF, a));
            dx += w + 6;
        }
    }

    /** One card at {@code offset} cards from the middle: scaled down, pushed aside and faded the further out it is. */
    private void card(GuiGraphicsExtractor g, int i, float offset, int cardTop, float a) {
        float far = Math.min(Math.abs(offset), 2f);
        float scale = 1f - 0.22f * far;
        float cx = screenW / 2f + Math.signum(offset) * (1f - (float) Math.exp(-Math.abs(offset) * 1.1f)) * CARD_W * 1.15f;
        float cy = cardTop + CARD_H / 2f;
        float alpha = a * (1f - 0.35f * far);
        boolean middle = Math.abs(offset) < 0.5f;

        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx - CARD_W * scale / 2f, cy - CARD_H * scale / 2f);
        pose.scale(scale, scale);
        // A soft shadow under the card.
        Shapes.rounded(g, -4, 2, CARD_W + 4, CARD_H + 8, 8, fade(0x50000000, alpha));
        face(g, i, middle, alpha);
        // The frame: brighter on the middle card, and a flash just after it is applied.
        long since = System.currentTimeMillis() - flashAt;
        float flash = middle && since < FLASH_MS ? 1f - since / (float) FLASH_MS : 0f;
        if (flash > 0f) g.fill(0, 0, CARD_W, CARD_H, fade(0xFFFFFFFF, alpha * 0.45f * flash));
        int edge = middle ? (inUse(i) ? accent(i) : 0xC0FFFFFF) : 0x50FFFFFF;
        Shapes.roundedOutline(g, -1, -1, CARD_W + 1, CARD_H + 1, 3, fade(edge, alpha));
        pose.popMatrix();
    }

    // Input ---------------------------------------------------------------------------------------------------------

    /** True when the press landed on this row's cards. */
    boolean mouseClicked(double x, double y, int button, int top) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        int cardTop = cardTop(top);
        if (y < cardTop - 10 || y > cardTop + CARD_H + 10) return false;
        pressed = true;
        dragged = false;
        pressX = lastX = x;
        return true;
    }

    void mouseReleased(double x, double y) {
        if (!pressed) return;
        pressed = false;
        if (dragged) {
            wheel.release();
            return;
        }
        float left = (screenW - CARD_W) / 2f;
        if (x < left) wheel.step(-1);
        else if (x > left + CARD_W) wheel.step(1);
        else applyFocused();
    }

    /** Drops a press or drag still held, as when the GUI closes before the mouse is released. */
    void reset() {
        pressed = false;
        dragged = false;
    }

    void turn(int delta) {
        wheel.step(delta);
    }

    boolean keyPressed(int key) {
        switch (key) {
            case InputConstants.KEY_LEFT, InputConstants.KEY_A -> wheel.step(-1);
            case InputConstants.KEY_RIGHT, InputConstants.KEY_D -> wheel.step(1);
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE -> applyFocused();
            default -> {
                return false;
            }
        }
        return true;
    }

    private void applyFocused() {
        apply(wheel.centre());
        flashAt = System.currentTimeMillis();
    }

    static int fade(int color, float alpha) {
        int a = Math.round((color >>> 24) * Math.max(0f, Math.min(1f, alpha)));
        return a << 24 | (color & 0xFFFFFF);
    }
}
