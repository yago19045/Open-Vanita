package vanita.client.impl.seedmap;

/** The pixels of one map tile. Pure: runs on the SeedMap pool. */
public final class TilePainter {

    /** The optional layers baked into a tile. */
    public record Layers(boolean relief, boolean slime) {
    }

    private static final int SLIME = 0x40FF40;
    private static final float SLIME_ALPHA = 0.45f;

    private TilePainter() {
    }

    /** Tile ({@code tx}, {@code tz}) of level {@code level}: opaque ARGB, {@link MapView#TILE} squared, row by row. */
    public static int[] paint(DimWorld world, int level, int tx, int tz, Layers layers) {
        int size = MapView.TILE;
        int bpp = 1 << level;
        // Biomes are 4 blocks wide: closer than that, one sample covers several pixels.
        int step = Math.max(1, 4 / bpp);
        int n = size / step;
        long x0 = (long) tx * size * bpp;
        long z0 = (long) tz * size * bpp;
        boolean relief = layers.relief() && world.dim() == Dim.OVERWORLD;

        int[] colors = new int[n * n];
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++) colors[j * n + i] = BiomeColors.of(DimWorld.path(world.biome(blockX(x0, i, step, bpp), blockX(z0, j, step, bpp))));

        if (relief) {
            // One extra row and column on the north-west for the light direction.
            double[] h = new double[(n + 1) * (n + 1)];
            for (int j = 0; j <= n; j++)
                for (int i = 0; i <= n; i++) h[j * (n + 1) + i] = world.surface(blockX(x0, i - 1, step, bpp), blockX(z0, j - 1, step, bpp));
            double run = step * bpp;
            for (int j = 0; j < n; j++) {
                for (int i = 0; i < n; i++) {
                    double rise = h[(j + 1) * (n + 1) + i + 1] - h[j * (n + 1) + i];
                    float factor = (float) Math.max(0.55, Math.min(1.4, 1 + rise / run * 0.35));
                    colors[j * n + i] = shade(colors[j * n + i], factor);
                }
            }
        }

        boolean[] slime = null;
        int chunksPerSide = 0;
        if (layers.slime() && world.dim() == Dim.OVERWORLD && bpp <= 4) {
            chunksPerSide = size * bpp / 16;
            slime = new boolean[chunksPerSide * chunksPerSide];
            long cx0 = Math.floorDiv(x0, 16);
            long cz0 = Math.floorDiv(z0, 16);
            for (int j = 0; j < chunksPerSide; j++)
                for (int i = 0; i < chunksPerSide; i++) slime[j * chunksPerSide + i] = SlimeChunks.isSlime(world.seed(), (int) (cx0 + i), (int) (cz0 + j));
        }

        int[] out = new int[size * size];
        for (int py = 0; py < size; py++) {
            for (int px = 0; px < size; px++) {
                int rgb = colors[(py / step) * n + px / step];
                if (slime != null && slime[(py * bpp / 16) * chunksPerSide + px * bpp / 16]) rgb = blend(rgb, SLIME, SLIME_ALPHA);
                out[py * size + px] = 0xFF000000 | rgb;
            }
        }
        return out;
    }

    /** The block at the middle of sample {@code i} along one axis. */
    private static int blockX(long origin, int i, int step, int bpp) {
        return (int) (origin + (long) i * step * bpp + (long) step * bpp / 2);
    }

    private static int shade(int rgb, float factor) {
        int r = Math.min(255, Math.round(((rgb >> 16) & 0xFF) * factor));
        int g = Math.min(255, Math.round(((rgb >> 8) & 0xFF) * factor));
        int b = Math.min(255, Math.round((rgb & 0xFF) * factor));
        return (r << 16) | (g << 8) | b;
    }

    private static int blend(int rgb, int over, float alpha) {
        int r = Math.round(((rgb >> 16) & 0xFF) * (1 - alpha) + ((over >> 16) & 0xFF) * alpha);
        int g = Math.round(((rgb >> 8) & 0xFF) * (1 - alpha) + ((over >> 8) & 0xFF) * alpha);
        int b = Math.round((rgb & 0xFF) * (1 - alpha) + (over & 0xFF) * alpha);
        return (r << 16) | (g << 8) | b;
    }
}
