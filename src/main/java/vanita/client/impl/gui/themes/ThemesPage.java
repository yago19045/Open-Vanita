package vanita.client.impl.gui.themes;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/**
 * The ClickGUI's Themes tab: a page of wheels stacked top to bottom (Menu, Client). The mouse wheel turns a wheel
 * while the cursor is over its cards and scrolls the page everywhere else; the keys go to the row last used.
 * Render thread.
 */
public final class ThemesPage {
    private static final int START = 24, GAP = 18;
    private static final float SCROLL_STEP = 30f;

    private final List<WheelRow> rows = List.of(new MenuThemeRow(), new ClientThemeRow());
    private float scroll;
    private int focus;
    private int[] tops = new int[0];

    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, int alpha) {
        int screenH = g.guiHeight();
        int[] heights = new int[rows.size()];
        for (int i = 0; i < heights.length; i++) heights[i] = rows.get(i).height();
        scroll = ThemesLayout.clampScroll(scroll, ThemesLayout.contentHeight(heights, START, GAP), screenH);
        tops = ThemesLayout.tops(heights, START - Math.round(scroll), GAP);
        float a = alpha / 255f;
        for (int i = 0; i < rows.size(); i++) {
            if (tops[i] > screenH || tops[i] + heights[i] < 0) continue;
            rows.get(i).render(g, tops[i], mouseX, mouseY, a);
        }
    }

    public void mouseClicked(double x, double y, int button) {
        if (tops.length != rows.size()) return;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).mouseClicked(x, y, button, tops[i])) {
                focus = i;
                return;
            }
        }
    }

    public void mouseReleased(double x, double y) {
        for (WheelRow row : rows) row.mouseReleased(x, y);
    }

    /** Drops presses and drags still held: the GUI closed before the mouse was released. */
    public void reset() {
        for (WheelRow row : rows) row.reset();
    }

    public void mouseScrolled(double x, double y, double vertical) {
        if (vertical == 0) return;
        int row = ThemesLayout.rowAt(y, tops, WheelRow.HEADING_H, WheelRow.CARD_H);
        if (row >= 0) {
            rows.get(row).turn(vertical > 0 ? -1 : 1);
            focus = row;
            return;
        }
        scroll -= (float) vertical * SCROLL_STEP;
    }

    public boolean keyPressed(int key) {
        return rows.get(focus).keyPressed(key);
    }
}
