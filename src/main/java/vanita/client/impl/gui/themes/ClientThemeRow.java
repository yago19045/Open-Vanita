package vanita.client.impl.gui.themes;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.color.AccentColor;
import vanita.client.impl.gui.paint.GuiPainter;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.theme.ClientTheme;
import vanita.client.impl.theme.ClientThemeStore;
import vanita.client.impl.util.render.RenderUtil;
import vanita.client.impl.util.render.Shapes;

import java.awt.Color;

/**
 * The client themes, each card a small ClickGUI column drawn by that theme in the theme colour, and under the
 * wheel the theme colour itself: hue, saturation and brightness strips and a rainbow switch.
 */
final class ClientThemeRow extends WheelRow {
    private static final ClientTheme[] THEMES = ClientTheme.values();
    private static final int PICKER_H = 66, STRIP_W = 180, STRIP_H = 6, STRIP_GAP = 14;
    private static final String[] STRIPS = {"Hue", "Saturation", "Brightness"};

    /** The strip being dragged, or -1. */
    private int dragging = -1;
    private int pickerTop;
    private final float[] hsb;

    ClientThemeRow() {
        super(THEMES.length, ClientThemeStore.active().ordinal());
        Color base = AccentColor.getBase();
        hsb = Color.RGBtoHSB(base.getRed(), base.getGreen(), base.getBlue(), null);
    }

    @Override String heading() { return "Client"; }
    @Override int count() { return THEMES.length; }
    @Override String name(int i) { return THEMES[i].displayName(); }
    @Override String description(int i) { return THEMES[i].description(); }
    @Override boolean inUse(int i) { return THEMES[i] == ClientThemeStore.active(); }
    @Override int accent(int i) { return AccentColor.get(255).getRGB(); }
    @Override void apply(int i) { ClientThemeStore.set(THEMES[i]); }

    @Override
    int height() {
        return super.height() + PICKER_H;
    }

    @Override
    void render(GuiGraphicsExtractor g, int top, int mouseX, int mouseY, float a) {
        super.render(g, top, mouseX, mouseY, a);
        pickerTop = ThemesLayout.below(top, super.height());
        if (a > 0.01f) picker(g, mouseX, a);
    }

    private float stripLeft() {
        return (screenW - STRIP_W) / 2f;
    }

    private float stripTop(int k) {
        return pickerTop + 4 + k * STRIP_GAP;
    }

    private float rainbowTop() {
        return stripTop(STRIPS.length) + 2;
    }

    private void picker(GuiGraphicsExtractor g, int mouseX, float a) {
        float left = stripLeft();
        if (dragging >= 0) {
            hsb[dragging] = ThemesLayout.fraction(mouseX, left, STRIP_W);
            AccentColor.setBase(new Color(Color.HSBtoRGB(hsb[0], hsb[1], hsb[2])));
        }
        for (int k = 0; k < STRIPS.length; k++) {
            float y = stripTop(k);
            String label = STRIPS[k];
            Manager.FONT.draw(g, label, left - 6 - Manager.FONT.width(label), y - 2, fade(0xFFB8BECC, a), false);
            if (k == 0) {
                for (int s = 0; s < 60; s++) {
                    float x1 = left + STRIP_W * s / 60f;
                    float x2 = left + STRIP_W * (s + 1) / 60f;
                    RenderUtil.rect(g, x1, y, x2, y + STRIP_H, fade(0xFF000000 | Color.HSBtoRGB(s / 60f, 1f, 1f), a));
                }
            } else if (k == 1) {
                RenderUtil.horizontalGradient(g, left, y, left + STRIP_W, y + STRIP_H,
                        withAlpha(Color.HSBtoRGB(hsb[0], 0f, hsb[2]), a), withAlpha(Color.HSBtoRGB(hsb[0], 1f, hsb[2]), a));
            } else {
                RenderUtil.horizontalGradient(g, left, y, left + STRIP_W, y + STRIP_H,
                        withAlpha(0xFF000000, a), withAlpha(Color.HSBtoRGB(hsb[0], hsb[1], 1f), a));
            }
            Shapes.disc(g, left + hsb[k] * STRIP_W, y + STRIP_H / 2f, 3.5f, fade(0xFFFFFFFF, a));
        }
        String rainbow = AccentColor.isRainbow() ? "Rainbow: On" : "Rainbow: Off";
        float bw = Manager.FONT.width(rainbow) + 14, bx = (screenW - bw) / 2f, by = rainbowTop();
        Shapes.roundedOutline(g, bx, by, bx + bw, by + 14, 7, fade(AccentColor.isRainbow() ? AccentColor.get(255).getRGB() : 0x60FFFFFF, a));
        Manager.FONT.draw(g, rainbow, bx + 7, by + 3, fade(0xFFFFFFFF, a), false);
    }

    private static Color withAlpha(int rgb, float a) {
        return new Color((rgb & 0xFFFFFF) | (Math.round(255 * a) << 24), true);
    }

    @Override
    boolean mouseClicked(double x, double y, int button, int top) {
        // From this click's top, not the last frame's: the row may not have been drawn since the page scrolled.
        pickerTop = ThemesLayout.below(top, super.height());
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            float left = stripLeft();
            for (int k = 0; k < STRIPS.length; k++) {
                float sy = stripTop(k);
                if (x >= left - 4 && x <= left + STRIP_W + 4 && y >= sy - 4 && y <= sy + STRIP_H + 4) {
                    dragging = k;
                    return true;
                }
            }
            String rainbow = AccentColor.isRainbow() ? "Rainbow: On" : "Rainbow: Off";
            float bw = Manager.FONT.width(rainbow) + 14, bx = (screenW - bw) / 2f, by = rainbowTop();
            if (x >= bx && x <= bx + bw && y >= by && y <= by + 14) {
                AccentColor.setRainbow(!AccentColor.isRainbow());
                AccentColor.save();
                return true;
            }
        }
        return super.mouseClicked(x, y, button, top);
    }

    @Override
    void mouseReleased(double x, double y) {
        if (dragging >= 0) {
            dragging = -1;
            AccentColor.save();
            return;
        }
        super.mouseReleased(x, y);
    }

    @Override
    void reset() {
        if (dragging >= 0) AccentColor.save();
        dragging = -1;
        super.reset();
    }

    @Override
    void face(GuiGraphicsExtractor g, int i, boolean middle, float alpha) {
        g.fillGradient(0, 0, CARD_W, CARD_H, fade(0xFF1A1A24, alpha), fade(0xFF0B0B10, alpha));
        miniColumn(g, THEMES[i], alpha);
    }

    /** A small ClickGUI column as {@code theme} draws it; Custom is drawn the way the GUI draws it today. */
    private static void miniColumn(GuiGraphicsExtractor g, ClientTheme theme, float alpha) {
        float x = CARD_W / 2f - 55, x2 = x + 110, y = 16, header = 14, row = 13;
        float bottom = y + header + 2 + row * 5;
        int al = Math.round(255 * alpha);
        GuiPainter p = theme.painter();
        if (!p.frame(g, x, y, x2, y + header, bottom, "Combat", 12, y + 3, al)) {
            RenderUtil.rect(g, x, y, x2, bottom, scaled(GUI.INSTANCE.categoryBackground.get(), al));
            GUI.accent(g, x, y, x2, y + header, al);
            Manager.FONT.draw(g, "Combat", x + 2, y + 3, fade(0xFFFFFFFF, alpha), false);
        }
        String[] names = {"AutoCrystal", "Surround", "Speedmine"};
        boolean[] on = {true, false, true};
        float ry = y + header + 2;
        for (int k = 0; k < names.length; k++, ry += row) {
            if (!p.moduleRow(g, x + 1, ry, x2 - 1, ry + row, on[k] ? 1f : 0f, k == 2 ? 1f : 0f, al) && on[k]) {
                Color c = GUI.INSTANCE.enabledModule.get();
                GUI.accent(g, x + 1, ry, x2 - 1, ry + row, c, (int) (c.getAlpha() * alpha));
            }
            Manager.FONT.draw(g, names[k], x + 4, ry + 2, fade(0xFFFFFFFF, alpha), false);
        }
        if (!p.toggle(g, x + 1, ry, x2 - 1, ry + row, 1f, al)) {
            RenderUtil.rect(g, x + 1, ry, x2 - 1, ry + row, scaled(GUI.INSTANCE.theme.get(), al));
        }
        Manager.FONT.draw(g, "Rotate", x + 6, ry + 2, fade(0xFFFFFFFF, alpha), false);
        ry += row;
        if (!p.slider(g, x + 1, ry, x2 - 1, ry + row, 0.6f, al)) {
            RenderUtil.rect(g, x + 1, ry, x + 1 + (x2 - x - 2) * 0.6f, ry + row, scaled(GUI.INSTANCE.theme.get(), al));
        }
        Manager.FONT.draw(g, "Range", x + 6, ry + 2, fade(0xFFFFFFFF, alpha), false);
    }

    private static int scaled(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.round(c.getAlpha() * (alpha / 255f))).getRGB();
    }
}
