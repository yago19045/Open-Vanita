package vanita.client.impl.util.font;

import java.awt.Font;

public enum FontStyle {
    Plain(Font.PLAIN),
    Bold(Font.BOLD),
    Italic(Font.ITALIC),
    BoldItalic(Font.BOLD | Font.ITALIC);

    private final int awtStyle;

    FontStyle(int awtStyle) {
        this.awtStyle = awtStyle;
    }

    public int awtStyle() {
        return awtStyle;
    }
}
