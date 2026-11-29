package vanita.client.impl.seedmap;

/**
 * Where the map looks: the world point at the middle of the map area and the zoom, a power of two of blocks per GUI
 * pixel (-2: four pixels a block ... 8: 256 blocks a pixel). {@code mid} arguments are the map area's middle on
 * screen.
 */
public final class MapView {

    public static final int MIN_ZOOM = -2;
    public static final int MAX_ZOOM = 8;
    /** Pixels per side of a map tile. */
    public static final int TILE = 128;

    /** Tiles from {@code x0},{@code z0} to {@code x1},{@code z1}, both ends included. */
    public record TileRange(int x0, int z0, int x1, int z1) {
    }

    private double centerX;
    private double centerZ;
    private int zoom = 2;

    public double centerX() {
        return centerX;
    }

    public double centerZ() {
        return centerZ;
    }

    public int zoom() {
        return zoom;
    }

    /** The tile level drawn: tiles never go finer than a block a pixel, closer zooms stretch them. */
    public int level() {
        return Math.max(0, zoom);
    }

    public double blocksPerPixel() {
        return Math.scalb(1.0, zoom);
    }

    public void center(double x, double z) {
        centerX = x;
        centerZ = z;
    }

    /** Moves the map with a mouse drag of ({@code dx}, {@code dy}) pixels. */
    public void drag(double dx, double dy) {
        centerX -= dx * blocksPerPixel();
        centerZ -= dy * blocksPerPixel();
    }

    /** Zooms {@code steps} in (negative: out), keeping the world point under ({@code sx}, {@code sy}) in place. */
    public void zoomAt(int steps, double sx, double sy, double midX, double midY) {
        double wx = worldX(sx, midX);
        double wz = worldZ(sy, midY);
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom - steps));
        centerX = wx - (sx - midX) * blocksPerPixel();
        centerZ = wz - (sy - midY) * blocksPerPixel();
    }

    public double worldX(double sx, double midX) {
        return centerX + (sx - midX) * blocksPerPixel();
    }

    public double worldZ(double sy, double midY) {
        return centerZ + (sy - midY) * blocksPerPixel();
    }

    public double screenX(double wx, double midX) {
        return midX + (wx - centerX) / blocksPerPixel();
    }

    public double screenY(double wz, double midY) {
        return midY + (wz - centerZ) / blocksPerPixel();
    }

    /** The tiles of {@link #level()} a {@code w}x{@code h} map area shows. */
    public TileRange tiles(double w, double h) {
        double bpp = blocksPerPixel();
        long size = (long) TILE << level();
        double left = centerX - w / 2 * bpp;
        double top = centerZ - h / 2 * bpp;
        double right = centerX + w / 2 * bpp;
        double bottom = centerZ + h / 2 * bpp;
        return new TileRange(
                (int) Math.floorDiv((long) Math.floor(left), size),
                (int) Math.floorDiv((long) Math.floor(top), size),
                (int) Math.floorDiv((long) Math.ceil(right) - 1, size),
                (int) Math.floorDiv((long) Math.ceil(bottom) - 1, size));
    }
}
