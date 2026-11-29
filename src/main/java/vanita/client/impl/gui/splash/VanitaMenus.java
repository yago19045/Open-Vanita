package vanita.client.impl.gui.splash;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import vanita.client.impl.gui.alts.AltManagerScreen;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.FontModule;
import vanita.client.impl.util.render.Shapes;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The Vanita look for Minecraft's own menus, in the colours of the menu theme in use ({@link MenuThemeStore}): the
 * theme's backdrop behind them out of a world, its veil over the world in one, the title screen's buttons, and themed
 * sliders, checkboxes, text fields, tabs, lists and scrollbars in place of the stone sprites. With the Font module on,
 * their text uses its font.
 *
 * <p>Only while a styled screen is being drawn ({@link #begin}/{@link #end}, around
 * {@code Screen.extractRenderStateWithTooltipAndSubtitles}), so the HUD under a pause menu keeps its own look.
 * Inventories, chat, signs and books keep theirs. Render thread.</p>
 */
public final class VanitaMenus {
    private static boolean active;
    private static Font font;

    private VanitaMenus() {}

    /** The screens drawn in this style: the title screen, the alt manager, and Minecraft's own menus. */
    public static boolean styled(Screen screen) {
        if (screen == null) return false;
        if (screen instanceof TitleScreen || screen instanceof AltManagerScreen) return true;
        if (!screen.getClass().getName().startsWith("net.minecraft.")) return false;
        return !(screen instanceof AbstractContainerScreen<?>) && !(screen instanceof ChatScreen)
                && !(screen instanceof AbstractSignEditScreen) && !(screen instanceof BookEditScreen)
                && !(screen instanceof BookViewScreen);
    }

    /** A screen starts drawing. */
    public static void begin(Screen screen) {
        active = styled(screen);
        font = null;
        if (!active || FontModule.INSTANCE == null || !FontModule.INSTANCE.isEnabled() || Manager.FONT == null) return;
        try {
            if (Manager.FONT.customActive()) font = Manager.FONT.activeFont();
        } catch (RuntimeException e) {
            font = null;
        }
    }

    /** The colours of the menu theme in use. */
    private static MenuPalette p() {
        return MenuThemeStore.active().palette();
    }

    public static void end() {
        active = false;
        font = null;
    }

    /** True while a styled screen is drawing. */
    public static boolean active() {
        return active;
    }

    /** The font for Minecraft's text in a styled screen: the Font module's when it is on, else unchanged. */
    public static Font font(Font asked) {
        // Only compared, never drawn with: the vanilla font is the one replaced.
        return font != null && asked == Minecraft.getInstance().font ? font : asked;
    }

    // Backgrounds --------------------------------------------------------------------------------------------------

    /** In place of the panorama and its blur: the theme's backdrop, no moon. */
    public static void forest(GuiGraphicsExtractor graphics, int width, int height) {
        TitleScreenStyle.backdrop(graphics, width, height, -10000, -10000, 1);
    }

    /** The menu's darkening: the theme's veil over a world, a light shade over its backdrop out of one. */
    public static void menuBackground(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        if (MC.level != null) graphics.fillGradient(x, y, x + width, y + height, p().veilTop(), p().veilBottom());
        else graphics.fill(x, y, x + width, y + height, p().shade());
    }

    /** In-game menus (the pause menu and the like) over the world. */
    public static void transparentBackground(GuiGraphicsExtractor graphics, int width, int height) {
        graphics.fillGradient(0, 0, width, height, p().veilTop(), p().veilBottom());
    }

    public static void listBackground(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
        graphics.fill(x0, y0, x1, y1, p().listFill());
    }

    /** A fine line above and below a list, in place of the dirt separators. */
    public static void listSeparators(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
        int line = p().listLine();
        graphics.fill(x0, y0 - 1, x1, y0, line);
        graphics.fill(x0, y1, x1, y1 + 1, line);
    }

    public static void selection(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        MenuPalette p = p();
        Shapes.rounded(graphics, x, y, x + width, y + height, 3, p.selectionFill());
        Shapes.roundedOutline(graphics, x, y, x + width, y + height, 3, p.selectionEdge());
    }

    // Sprites ------------------------------------------------------------------------------------------------------

    /**
     * Draws the Vanita version of one of Minecraft's widget sprites and answers true, or answers false for any other
     * sprite. {@code color} is the tint the sprite was asked with; its alpha fades ours.
     */
    public static boolean sprite(GuiGraphicsExtractor graphics, Identifier id, int x, int y, int w, int h, int color) {
        if (!active || !"minecraft".equals(id.getNamespace()) || w <= 0 || h <= 0) return false;
        float alpha = ARGB.alphaFloat(color);
        MenuPalette p = p();
        switch (id.getPath()) {
            case "widget/button" -> TitleScreenStyle.skin(graphics, x, y, w, h, TitleScreenStyle.Skin.REST, alpha);
            case "widget/button_highlighted" -> TitleScreenStyle.skin(graphics, x, y, w, h, TitleScreenStyle.Skin.HOVER, alpha);
            case "widget/button_disabled" -> TitleScreenStyle.skin(graphics, x, y, w, h, TitleScreenStyle.Skin.OFF, alpha);
            case "widget/slider" -> TitleScreenStyle.skin(graphics, x, y, w, h, TitleScreenStyle.Skin.REST, alpha);
            case "widget/slider_highlighted" -> TitleScreenStyle.skin(graphics, x, y, w, h, TitleScreenStyle.Skin.HOVER, alpha);
            case "widget/slider_handle" -> handle(graphics, x, y, w, h, p.sliderHandle(), alpha);
            case "widget/slider_handle_highlighted" -> handle(graphics, x, y, w, h, p.sliderHandleHot(), alpha);
            case "widget/text_field" -> field(graphics, x, y, w, h, p.fieldEdge(), alpha);
            case "widget/text_field_highlighted" -> field(graphics, x, y, w, h, p.fieldEdgeHot(), alpha);
            case "widget/checkbox" -> checkbox(graphics, x, y, w, h, false, false, alpha);
            case "widget/checkbox_highlighted" -> checkbox(graphics, x, y, w, h, false, true, alpha);
            case "widget/checkbox_selected" -> checkbox(graphics, x, y, w, h, true, false, alpha);
            case "widget/checkbox_selected_highlighted" -> checkbox(graphics, x, y, w, h, true, true, alpha);
            case "widget/tab" -> tab(graphics, x, y, w, h, false, false, alpha);
            case "widget/tab_highlighted" -> tab(graphics, x, y, w, h, false, true, alpha);
            case "widget/tab_selected" -> tab(graphics, x, y, w, h, true, false, alpha);
            case "widget/tab_selected_highlighted" -> tab(graphics, x, y, w, h, true, true, alpha);
            case "widget/scroller" -> Shapes.rounded(graphics, x, y, x + w, y + h, Math.min(3, w / 2f), fade(p.scrollBar(), alpha));
            case "widget/scroller_background" -> Shapes.rounded(graphics, x, y, x + w, y + h, Math.min(3, w / 2f), fade(p.scrollTrack(), alpha));
            default -> {
                return false;
            }
        }
        return true;
    }

    private static void handle(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int color, float alpha) {
        float inset = Math.min(1, w / 4f);
        Shapes.rounded(graphics, x + inset, y, x + w - inset, y + h, Math.min(3, w / 2f), fade(color, alpha));
    }

    private static void field(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int edge, float alpha) {
        float radius = Math.min(3, h / 2f);
        Shapes.rounded(graphics, x, y, x + w, y + h, radius, fade(p().fieldFill(), alpha));
        Shapes.roundedOutline(graphics, x, y, x + w, y + h, radius, fade(edge, alpha));
    }

    private static void checkbox(GuiGraphicsExtractor graphics, int x, int y, int w, int h, boolean on, boolean hot, float alpha) {
        MenuPalette p = p();
        float radius = Math.min(3, Math.min(w, h) / 3f);
        Shapes.rounded(graphics, x, y, x + w, y + h, radius, fade(p.checkFill(), alpha));
        Shapes.roundedOutline(graphics, x, y, x + w, y + h, radius, fade(hot ? p.fieldEdgeHot() : p.fieldEdge(), alpha));
        if (on) {
            float inset = Math.max(3, Math.min(w, h) / 4f);
            Shapes.rounded(graphics, x + inset, y + inset, x + w - inset, y + h - inset, Math.max(1, radius - 1),
                    fade(hot ? p.sliderHandleHot() : p.checkMark(), alpha));
        }
    }

    private static void tab(GuiGraphicsExtractor graphics, int x, int y, int w, int h, boolean selected, boolean hot, float alpha) {
        TitleScreenStyle.skin(graphics, x, y, w, h,
                selected || hot ? TitleScreenStyle.Skin.HOVER : TitleScreenStyle.Skin.REST, alpha * (selected ? 1f : 0.8f));
        if (selected) graphics.fill(x + 3, y + h - 2, x + w - 3, y + h, fade(p().fieldEdgeHot(), alpha));
    }

    private static int fade(int color, float alpha) {
        int a = Math.round((color >>> 24) * Math.max(0f, Math.min(1f, alpha)));
        return a << 24 | (color & 0xFFFFFF);
    }
}
