package vanita.client.impl.gui.spotify;

/**
 * Where the Spotify page's cards go on a {@code width}×{@code height} screen (GUI units). Wide screens get
 * Playlists | Now Playing | Search over Queue; narrow ones a single side card with tabs.
 */
public record SpotifyLayout(boolean tabs, Rect side, Rect center, Rect right, Rect search, Rect queue, Rect bottom) {

    /** Leaves a lane for the 14 px arrows at the left and right edges. */
    public static final float MARGIN_X = 22;
    public static final float MARGIN_Y = 16;
    public static final float GAP = 8;
    public static final float BOTTOM_H = 14;
    public static final float TABS_BELOW = 520;
    /** What the Now Playing card needs under the cover: names, progress, controls, device and volume. */
    public static final float BELOW_COVER = 88;

    public record Rect(float x, float y, float w, float h) {

        public float right() {
            return x + w;
        }

        public float bottom() {
            return y + h;
        }

        public boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    /** Where the cover goes in the Now Playing card, whole pixels so its frame sits on it. */
    public static Rect cover(Rect center, float screenH, float headerH) {
        float top = headerH + 8;
        float size = Math.min(center.w() - 24, screenH * 0.42f);
        size = Math.round(Math.max(24, Math.min(size, center.h() - top - BELOW_COVER)));
        return new Rect(Math.round(center.x() + (center.w() - size) / 2), center.y() + top, size, size);
    }

    public static SpotifyLayout of(float width, float height) {
        float top = MARGIN_Y;
        Rect bottom = new Rect(MARGIN_X, height - GAP - BOTTOM_H, width - 2 * MARGIN_X, BOTTOM_H);
        float cardsH = bottom.y() - GAP - top;
        if (width < TABS_BELOW) {
            float sideW = Math.max(150, width * 0.36f);
            Rect side = new Rect(MARGIN_X, top, sideW, cardsH);
            Rect center = new Rect(side.right() + GAP, top, width - MARGIN_X - side.right() - GAP, cardsH);
            return new SpotifyLayout(true, side, center, null, side, side, bottom);
        }
        float sideW = Math.max(150, width * 0.24f);
        Rect left = new Rect(MARGIN_X, top, sideW, cardsH);
        Rect right = new Rect(width - MARGIN_X - sideW, top, sideW, cardsH);
        Rect center = new Rect(left.right() + GAP, top, right.x() - GAP - left.right() - GAP, cardsH);
        float searchH = (cardsH - GAP) / 2;
        Rect search = new Rect(right.x(), top, sideW, searchH);
        Rect queue = new Rect(right.x(), top + searchH + GAP, sideW, cardsH - searchH - GAP);
        return new SpotifyLayout(false, left, center, right, search, queue, bottom);
    }
}
