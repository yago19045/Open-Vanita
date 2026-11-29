package vanita.client.impl.gui.themes;

/** Pure layout of the Themes page: rows stacked top to bottom, the page scroll, and where the wheel turns a row. */
final class ThemesLayout {
    /** Past a card's top and bottom by this much the mouse wheel still turns that row. */
    private static final int CARD_SLOP = 10;

    private ThemesLayout() {}

    /** Each row's top, the first at {@code start}, each next one {@code gap} below the previous. */
    static int[] tops(int[] heights, int start, int gap) {
        int[] tops = new int[heights.length];
        int y = start;
        for (int i = 0; i < heights.length; i++) {
            tops[i] = y;
            y += heights[i] + gap;
        }
        return tops;
    }

    /** The page's full height: the rows, their gaps and {@code start} above and below. */
    static int contentHeight(int[] heights, int start, int gap) {
        int sum = 2 * start;
        for (int h : heights) sum += h;
        return sum + gap * Math.max(0, heights.length - 1);
    }

    /** {@code scroll} kept between 0 and how far the content runs past the screen. */
    static float clampScroll(float scroll, int content, int screenH) {
        return Math.max(0f, Math.min(scroll, Math.max(0, content - screenH)));
    }

    /** The row whose card band holds {@code y}, or -1 when the wheel should scroll the page. */
    static int rowAt(double y, int[] tops, int cardOffset, int cardH) {
        for (int i = 0; i < tops.length; i++) {
            int top = tops[i] + cardOffset;
            if (y >= top - CARD_SLOP && y <= top + cardH + CARD_SLOP) return i;
        }
        return -1;
    }

    /** The top of what a row draws under its wheel: {@code wheelHeight} below the row's {@code top}. */
    static int below(int top, int wheelHeight) {
        return top + wheelHeight;
    }

    /** Where {@code x} falls along a strip, 0 to 1. */
    static float fraction(double x, float left, float width) {
        return (float) Math.max(0.0, Math.min(1.0, (x - left) / width));
    }
}
