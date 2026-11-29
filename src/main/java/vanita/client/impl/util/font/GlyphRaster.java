package vanita.client.impl.util.font;

/** Raster pixels plus metrics in GUI units; bearings are measured from the baseline. */
public record GlyphRaster(int width, int height, int[] argb,
                          float advance, float bearingLeft, float bearingTop, float oversample) {
    public GlyphRaster {
        argb = argb.clone();
    }

    @Override
    public int[] argb() {
        return argb.clone();
    }

    public boolean hasVisiblePixel() {
        for (int pixel : argb) {
            if ((pixel >>> 24) != 0) {
                return true;
            }
        }
        return false;
    }
}
