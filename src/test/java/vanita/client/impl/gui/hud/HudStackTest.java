package vanita.client.impl.gui.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class HudStackTest {

    @Test
    void secondElementInTheBottomCornerGoesAboveTheFirst() {
        // Coordinates at the bottom-left, then Spotify dropped on the same spot.
        float[][] rects = {{2, 300, 80, 9}, {2, 300, 60, 9}};
        float[] shifts = Hud.stackShifts(rects, new boolean[]{true, true}, 1);
        assertArrayEquals(new float[]{0, -10}, shifts);
    }

    @Test
    void onTheTopHalfItGoesBelow() {
        float[][] rects = {{2, 2, 80, 9}, {10, 5, 60, 9}};
        assertArrayEquals(new float[]{0, 7}, Hud.stackShifts(rects, new boolean[]{false, false}, 1));
    }

    @Test
    void elementsApartStayWhereTheyAre() {
        float[][] rects = {{2, 300, 80, 9}, {200, 300, 60, 9}};
        assertArrayEquals(new float[]{0, 0}, Hud.stackShifts(rects, new boolean[]{true, true}, 1));
    }

    @Test
    void thirdStacksOverBoth() {
        float[][] rects = {{2, 300, 80, 9}, {2, 300, 60, 9}, {2, 300, 40, 9}};
        assertArrayEquals(new float[]{0, -10, -20}, Hud.stackShifts(rects, new boolean[]{true, true, true}, 1));
    }

    @Test
    void withTheFirstGoneTheNextFallsBack() {
        float[][] rects = {{2, 300, 60, 9}};
        assertArrayEquals(new float[]{0}, Hud.stackShifts(rects, new boolean[]{true}, 1));
    }
}
