package vanita.client.impl.gui.spotify;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.spotify.SpotifyLayout.Rect;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpotifyLayoutTest {

    private static List<Rect> cards(SpotifyLayout layout) {
        List<Rect> cards = new ArrayList<>();
        cards.add(layout.center());
        cards.add(layout.bottom());
        if (layout.tabs()) {
            cards.add(layout.side());
        } else {
            cards.add(layout.side());
            cards.add(layout.search());
            cards.add(layout.queue());
        }
        return cards;
    }

    private static boolean overlap(Rect a, Rect b) {
        return a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom();
    }

    private static void check(float w, float h) {
        SpotifyLayout layout = SpotifyLayout.of(w, h);
        List<Rect> cards = cards(layout);
        for (Rect card : cards) {
            assertTrue(card.x() >= 0 && card.y() >= 0 && card.right() <= w && card.bottom() <= h, card + " leaves " + w + "x" + h);
            assertTrue(card.w() > 0 && card.h() > 0, card + " is empty");
        }
        for (int i = 0; i < cards.size(); i++)
            for (int j = i + 1; j < cards.size(); j++)
                assertFalse(overlap(cards.get(i), cards.get(j)), cards.get(i) + " overlaps " + cards.get(j));
        // The arrows' lanes at the edges stay free.
        for (Rect card : cards) assertTrue(card.x() >= 18 && card.right() <= w - 18);
    }

    private static void checkCover(float w, float h, float header) {
        Rect center = SpotifyLayout.of(w, h).center();
        Rect cover = SpotifyLayout.cover(center, h, header);
        assertTrue(cover.w() == cover.h() && cover.w() >= 24, cover + " is not a usable square");
        assertTrue(cover.x() >= center.x() && cover.right() <= center.right(), cover + " leaves " + center);
        assertTrue(cover.y() >= center.y() + header, cover + " is under the header");
        assertTrue(cover.bottom() + SpotifyLayout.BELOW_COVER <= center.bottom(), cover + " leaves no room for the controls");
    }

    @Test
    void coverLeavesRoomForTheHeaderAndControls() {
        for (float header : new float[]{12, 16, 20}) {
            checkCover(427, 240, header);
            checkCover(640, 360, header);
            checkCover(960, 540, header);
        }
    }

    @Test
    void cardsFitTheCommonScreens() {
        check(427, 240);
        check(640, 360);
        check(960, 540);
    }

    @Test
    void narrowScreensUseTabs() {
        SpotifyLayout narrow = SpotifyLayout.of(427, 240);
        assertTrue(narrow.tabs());
        assertNull(narrow.right());
        assertFalse(SpotifyLayout.of(640, 360).tabs());
        assertTrue(SpotifyLayout.of(519, 300).tabs());
        assertFalse(SpotifyLayout.of(520, 300).tabs());
    }

    @Test
    void searchSitsAboveTheQueue() {
        SpotifyLayout wide = SpotifyLayout.of(960, 540);
        assertTrue(wide.search().bottom() <= wide.queue().y());
        assertTrue(wide.search().x() == wide.queue().x());
    }
}
