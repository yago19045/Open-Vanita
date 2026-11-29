package vanita.client.impl.seedmap;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MapViewTest {

    private final MapView view = new MapView();

    @Test
    void screenAndWorldRoundTrip() {
        view.center(100, -50);
        view.zoomAt(0, 0, 0, 0, 0);
        assertEquals(2, view.zoom());
        assertEquals(4.0, view.blocksPerPixel());
        assertEquals(140.0, view.worldX(210, 200), 1e-9);
        assertEquals(-90.0, view.worldZ(90, 100), 1e-9);
        assertEquals(210.0, view.screenX(140, 200), 1e-9);
        assertEquals(90.0, view.screenY(-90, 100), 1e-9);
    }

    @Test
    void zoomKeepsThePointUnderTheCursor() {
        view.center(1000, 2000);
        double wx = view.worldX(350, 200);
        double wz = view.worldZ(40, 100);
        view.zoomAt(1, 350, 40, 200, 100);
        assertEquals(1, view.zoom());
        assertEquals(wx, view.worldX(350, 200), 1e-9);
        assertEquals(wz, view.worldZ(40, 100), 1e-9);
    }

    @Test
    void zoomStopsAtTheEnds() {
        view.zoomAt(50, 0, 0, 0, 0);
        assertEquals(MapView.MIN_ZOOM, view.zoom());
        assertEquals(0, view.level());
        view.zoomAt(-50, 0, 0, 0, 0);
        assertEquals(MapView.MAX_ZOOM, view.zoom());
        assertEquals(8, view.level());
    }

    @Test
    void dragMovesTheOtherWay() {
        view.zoomAt(2, 0, 0, 0, 0);
        assertEquals(0, view.zoom());
        view.drag(10, -4);
        assertEquals(-10.0, view.centerX(), 1e-9);
        assertEquals(4.0, view.centerZ(), 1e-9);
    }

    @Test
    void tilesCoverTheArea() {
        view.zoomAt(2, 0, 0, 0, 0);
        MapView.TileRange r = view.tiles(256, 256);
        assertEquals(new MapView.TileRange(-1, -1, 0, 0), r);
        view.center(130, 0);
        assertEquals(new MapView.TileRange(0, -1, 2, 0), view.tiles(256, 256));
    }
}
