package vanita.client.impl.gui.splash;

/**
 * Every colour a menu theme paints Minecraft's screens with (ARGB). {@code glow} is RGB only: the moon's halo, whose
 * alpha comes from the pulse.
 */
public record MenuPalette(Skin rest, Skin hot, Skin off,
                          int accent, int text, int textDim,
                          int sliderHandle, int sliderHandleHot,
                          int fieldFill, int fieldEdge, int fieldEdgeHot,
                          int checkFill, int checkMark,
                          int scrollTrack, int scrollBar,
                          int listFill, int listLine,
                          int selectionFill, int selectionEdge,
                          int veilTop, int veilBottom, int shade,
                          int skyTop, int skyBottom, int glow) {

    /** One button look: the fill from top to bottom, the border, and the light along the top. */
    public record Skin(int top, int bottom, int border, int highlight) {}
}
