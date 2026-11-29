package vanita.client.impl.theme;

import vanita.client.impl.gui.paint.GlassPainter;
import vanita.client.impl.gui.paint.GuiPainter;

/** A look for the whole client: the colour rule of every colour setting and how the ClickGUI and HUD are drawn. */
public enum ClientTheme {
    CUSTOM("Custom", "Your own colours, drawn as always"),
    LIQUID_GLASS("Liquid Glass", "Frosted glass in one colour");

    private final String displayName;
    private final String description;

    ClientTheme(String displayName, String description) {
        this.displayName = displayName;
        this.description = description;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }

    /** True when every colour setting shows the theme colour (with its shade and its own alpha). */
    public boolean locksColours() {
        return this != CUSTOM;
    }

    /** How this theme draws the ClickGUI and the HUD. */
    public GuiPainter painter() {
        return switch (this) {
            case CUSTOM -> GuiPainter.CUSTOM;
            case LIQUID_GLASS -> GlassPainter.INSTANCE;
        };
    }
}
