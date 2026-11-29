package vanita.client.impl.gui.paint;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * How the ClickGUI and the HUD are drawn under a client theme. Coordinates are GUI units; {@code alpha} is the
 * caller's fade, 0 to 255. Each call answers whether it drew; on false the caller draws its own look, which is how
 * the Custom theme keeps today's drawing exactly.
 */
public interface GuiPainter {
    GuiPainter CUSTOM = new GuiPainter() {};

    /** A column: background from {@code y} to {@code bottom}, header to {@code headerBottom}, title and count. */
    default boolean frame(GuiGraphicsExtractor g, float x, float y, float x2, float headerBottom, float bottom,
                          String title, int count, float textY, int alpha) {
        return false;
    }

    /** A module row's background; {@code enabled} and {@code hover} run 0 to 1 with their animations. */
    default boolean moduleRow(GuiGraphicsExtractor g, float x, float y, float x2, float y2, float enabled, float hover, int alpha) {
        return false;
    }

    /** A boolean setting row's switch; {@code on} runs 0 to 1. */
    default boolean toggle(GuiGraphicsExtractor g, float x, float y, float x2, float y2, float on, int alpha) {
        return false;
    }

    /** Width the switch takes at the row's right end, kept free of the label. */
    default float toggleRoom() {
        return 0f;
    }

    /** A number setting row's bar; {@code fill} runs 0 to 1. */
    default boolean slider(GuiGraphicsExtractor g, float x, float y, float x2, float y2, float fill, int alpha) {
        return false;
    }

    /** An enum or choice setting row's background. */
    default boolean choiceRow(GuiGraphicsExtractor g, float x, float y, float x2, float y2, int alpha) {
        return false;
    }

    /** The frame around a module's open settings; {@code enabled} runs 0 to 1 with the module's animation. */
    default boolean settingsFrame(GuiGraphicsExtractor g, float x, float y, float x2, float y2, float enabled, int alpha) {
        return false;
    }

    /** A setting row's hover; {@code hover} runs 0 to 1. */
    default boolean hover(GuiGraphicsExtractor g, float x, float y, float x2, float y2, float hover, int alpha) {
        return false;
    }

    /** A column's scroll bar thumb. */
    default boolean scrollBar(GuiGraphicsExtractor g, float x, float y, float x2, float y2, int alpha) {
        return false;
    }

    /** The plate behind a HUD text element. */
    default boolean hudPlate(GuiGraphicsExtractor g, float x, float y, float x2, float y2, int alpha) {
        return false;
    }

    /** {@code argb} with its alpha multiplied by {@code factor}, clamped to 0..1. */
    static int fade(int argb, float factor) {
        int a = Math.round((argb >>> 24) * Math.max(0f, Math.min(1f, factor)));
        return a << 24 | (argb & 0xFFFFFF);
    }
}
