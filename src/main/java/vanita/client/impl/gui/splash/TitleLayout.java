package vanita.client.impl.gui.splash;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.joml.Matrix3x2fStack;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Where each menu theme puts the title screen's buttons and how it draws them. Forest keeps Minecraft's layout;
 * Horizon lines the main buttons up as glass tiles with icons, Arcane stacks them as cards, Glass as a column of
 * pills. Buttons keep what they do: only their bounds and look change, and buttons it does not know stay where
 * Minecraft put them. Render thread.
 */
public final class TitleLayout {
    /** What a title screen button is for. */
    enum Role { SINGLEPLAYER, MULTIPLAYER, REALMS, ALTS, OPTIONS, QUIT, LANGUAGE, ACCESSIBILITY, OTHER }

    /** How a button the layout owns is drawn. */
    private enum Kind { TILE, CARD, PILL }

    private record Placed(Kind kind, Role role, String subtitle) {}

    private static final int TILE = 34, TILE_GAP = 10;
    private static final Map<AbstractWidget, Placed> PLACED = new WeakHashMap<>();

    private TitleLayout() {}

    /** The role of a button whose message has this translation key, or this literal text when it has none. */
    static Role role(String key, String literal) {
        if (key != null) {
            return switch (key) {
                case "menu.singleplayer" -> Role.SINGLEPLAYER;
                case "menu.multiplayer" -> Role.MULTIPLAYER;
                case "menu.online" -> Role.REALMS;
                case "menu.options" -> Role.OPTIONS;
                case "menu.quit" -> Role.QUIT;
                case "options.language" -> Role.LANGUAGE;
                case "options.accessibility" -> Role.ACCESSIBILITY;
                default -> Role.OTHER;
            };
        }
        return "Alts".equals(literal) ? Role.ALTS : Role.OTHER;
    }

    static Role role(Component message) {
        if (message.getContents() instanceof TranslatableContents translatable) return role(translatable.getKey(), null);
        return role(null, message.getString());
    }

    /** Lays the title screen's buttons out for {@code theme}; called once its widgets exist. */
    public static void apply(MenuTheme theme, int width, int height, List<? extends GuiEventListener> children) {
        PLACED.clear();
        if (theme == MenuTheme.FOREST) return;
        int cornerX = width - 4;
        for (GuiEventListener child : children) {
            if (!(child instanceof AbstractWidget widget)) continue;
            Role role = role(widget.getMessage());
            // Small square buttons (language, accessibility, friends) line up in the bottom-right corner.
            boolean small = role == Role.LANGUAGE || role == Role.ACCESSIBILITY
                    || role == Role.OTHER && widget.getWidth() == 20 && widget.getHeight() == 20;
            if (small) {
                cornerX -= 20;
                widget.setRectangle(20, 20, cornerX, height - 36);
                cornerX -= 4;
                continue;
            }
            if (role == Role.OTHER || theme == MenuTheme.HORIZON && role == Role.REALMS) continue;
            int[] b = bounds(theme, role, width, height);
            if (b == null) continue;
            widget.setRectangle(b[2], b[3], b[0], b[1]);
            PLACED.put(widget, new Placed(kind(theme), role, theme == MenuTheme.ARCANE ? subtitle(role) : null));
        }
        // Horizon puts Realms in the corner too, left of the small buttons.
        if (theme == MenuTheme.HORIZON) {
            for (GuiEventListener child : children) {
                if (child instanceof AbstractWidget widget && role(widget.getMessage()) == Role.REALMS) {
                    widget.setRectangle(90, 20, cornerX - 90, height - 36);
                }
            }
        }
    }

    /** Where {@code theme} puts the button of {@code role} on a {@code width}x{@code height} screen: {x, y, w, h}, or null. */
    static int[] bounds(MenuTheme theme, Role role, int width, int height) {
        int cx = width / 2;
        switch (theme) {
            case FOREST -> {
                int top = height / 4 + 48;
                return switch (role) {
                    case SINGLEPLAYER -> new int[]{cx - 100, top, 200, 20};
                    case MULTIPLAYER -> new int[]{cx - 100, top + 24, 200, 20};
                    case REALMS -> new int[]{cx - 100, top + 48, 200, 20};
                    case OPTIONS -> new int[]{cx - 100, top + 84, 98, 20};
                    case QUIT -> new int[]{cx + 2, top + 84, 98, 20};
                    default -> null;
                };
            }
            case HORIZON -> {
                int index = switch (role) {
                    case SINGLEPLAYER -> 0;
                    case MULTIPLAYER -> 1;
                    case ALTS -> 2;
                    case OPTIONS -> 3;
                    case QUIT -> 4;
                    default -> -1;
                };
                if (index < 0) return null;
                int row = 5 * TILE + 4 * TILE_GAP;
                return new int[]{cx - row / 2 + index * (TILE + TILE_GAP), height / 2 - 10, TILE, TILE};
            }
            case ARCANE -> {
                int top = height / 4 + 36;
                return switch (role) {
                    case SINGLEPLAYER -> new int[]{cx - 110, top, 220, 44};
                    case MULTIPLAYER -> new int[]{cx - 110, top + 48, 108, 30};
                    case ALTS -> new int[]{cx + 2, top + 48, 108, 30};
                    case OPTIONS -> new int[]{cx - 110, top + 82, 108, 20};
                    case QUIT -> new int[]{cx + 2, top + 82, 108, 20};
                    case REALMS -> new int[]{cx - 110, top + 106, 220, 16};
                    default -> null;
                };
            }
            case GLASS -> {
                int index = switch (role) {
                    case SINGLEPLAYER -> 0;
                    case MULTIPLAYER -> 1;
                    case REALMS -> 2;
                    case ALTS -> 3;
                    case OPTIONS -> 4;
                    case QUIT -> 5;
                    default -> -1;
                };
                if (index < 0) return null;
                return new int[]{cx - 80, height / 4 + 34 + index * 22, 160, 18};
            }
        }
        return null;
    }

    private static Kind kind(MenuTheme theme) {
        return switch (theme) {
            case HORIZON -> Kind.TILE;
            case ARCANE -> Kind.CARD;
            default -> Kind.PILL;
        };
    }

    private static String subtitle(Role role) {
        return switch (role) {
            case SINGLEPLAYER -> "Your worlds";
            case MULTIPLAYER -> "Servers";
            case ALTS -> "Accounts";
            default -> null;
        };
    }

    /**
     * A miniature of {@code theme}'s title screen buttons for a {@code width}x{@code height} screen, drawn in its
     * palette at the current pose: what the theme wheel's cards show over the backdrop.
     */
    public static void preview(GuiGraphicsExtractor g, MenuTheme theme, int width, int height, float alpha) {
        MenuPalette p = theme.palette();
        for (Role role : Role.values()) {
            int[] b = bounds(theme, role, width, height);
            if (b == null) continue;
            int x = b[0], y = b[1], w = b[2], h = b[3];
            g.fillGradient(x, y, x + w, y + h, fade(p.rest().top(), alpha), fade(p.rest().bottom(), alpha));
            int edge = fade(p.rest().border(), alpha);
            g.fill(x, y, x + w, y + 1, edge);
            g.fill(x, y + h - 1, x + w, y + h, edge);
            g.fill(x, y + 1, x + 1, y + h - 1, edge);
            g.fill(x + w - 1, y + 1, x + w, y + h - 1, edge);
            if (theme == MenuTheme.HORIZON) MenuIcons.draw(g, role, x + w / 2f, y + h / 2f, 16, fade(p.text(), alpha));
        }
        if (!drawLogo(g, theme, width, height, alpha)) TitleScreenStyle.moon(g, width, height, alpha);
    }

    // Drawing ------------------------------------------------------------------------------------------------------

    /** Draws a button the layout owns and answers true; false for any other, which Minecraft draws. */
    public static boolean draw(GuiGraphicsExtractor g, AbstractButton button) {
        Placed placed = PLACED.get(button);
        if (placed == null) return false;
        MenuPalette p = MenuThemeStore.active().palette();
        Font font = VanitaMenus.font(Minecraft.getInstance().font);
        float alpha = button.getAlpha();
        boolean on = button.active;
        float lit = TitleScreenStyle.lit(button, on && button.isHoveredOrFocused());
        int x = button.getX(), y = button.getY(), w = button.getWidth(), h = button.getHeight();
        String label = button.getMessage().getString();
        int text = fade(on ? p.text() : p.textDim(), alpha);
        switch (placed.kind()) {
            case TILE -> {
                TitleScreenStyle.glass(g, x, y, w, h, on, alpha, lit);
                MenuIcons.draw(g, placed.role(), x + w / 2f, y + h / 2f, 16, text);
                if (lit > 0.01f) {
                    // The name slides up into place under the tile.
                    int ty = Math.round(y + h + 5 + (1f - lit) * 4f);
                    g.text(font, label, x + w / 2 - font.width(label) / 2, ty, fade(p.text(), alpha * lit));
                }
            }
            case CARD -> {
                y -= Math.round(2f * lit);
                TitleScreenStyle.glass(g, x, y, w, h, on, alpha, lit);
                g.fill(x + 4, y + 5, x + 5, y + h - 5, fade(p.accent(), alpha * (0.35f + 0.65f * lit)));
                if (placed.subtitle() != null && h >= 30) {
                    g.text(font, label, x + 10, y + h / 2 - 9, text);
                    g.text(font, placed.subtitle(), x + 10, y + h / 2 + 2, fade(p.textDim(), alpha));
                } else {
                    g.text(font, label, x + 10, y + (h - 8) / 2, text);
                }
            }
            case PILL -> {
                TitleScreenStyle.glass(g, x, y, w, h, on, alpha, lit);
                g.text(font, label, x + w / 2 - font.width(label) / 2, y + (h - 8) / 2, text);
            }
        }
        return true;
    }

    /** The theme's wordmark in place of the moon, and true; false for Forest, which keeps the moon. */
    public static boolean drawLogo(GuiGraphicsExtractor g, MenuTheme theme, int width, int height, float alpha) {
        if (theme == MenuTheme.FOREST) return false;
        MenuPalette p = theme.palette();
        Font font = VanitaMenus.font(Minecraft.getInstance().font);
        switch (theme) {
            case HORIZON -> wordmark(g, font, "VANITA", width / 2f, height / 2f - 52, 3f, 3, fade(p.text(), alpha), 0, alpha);
            case ARCANE -> wordmark(g, font, "Vanita", width / 2f, height / 4f + 6, 2.5f, 1, fade(p.text(), alpha), p.accent(), alpha);
            case GLASS -> wordmark(g, font, "vanita", width / 2f, height / 4f + 12, 1.5f, 2, fade(p.textDim(), alpha), 0, alpha);
            default -> {}
        }
        return true;
    }

    /** {@code word} centred on ({@code cx}, {@code cy}) at {@code scale}, {@code tracking} units between letters, with an optional glow. */
    private static void wordmark(GuiGraphicsExtractor g, Font font, String word, float cx, float cy, float scale, int tracking,
                                 int color, int glow, float alpha) {
        int width = 0;
        for (int i = 0; i < word.length(); i++) width += font.width(String.valueOf(word.charAt(i))) + (i > 0 ? tracking : 0);
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx - width * scale / 2f, cy - 4 * scale);
        pose.scale(scale, scale);
        if (glow != 0) {
            int halo = fade(glow, alpha * 0.35f);
            letters(g, font, word, tracking, -1, 0, halo);
            letters(g, font, word, tracking, 1, 0, halo);
            letters(g, font, word, tracking, 0, -1, halo);
            letters(g, font, word, tracking, 0, 1, halo);
        }
        letters(g, font, word, tracking, 0, 0, color);
        pose.popMatrix();
    }

    private static void letters(GuiGraphicsExtractor g, Font font, String word, int tracking, int dx, int dy, int color) {
        int x = dx;
        for (int i = 0; i < word.length(); i++) {
            String letter = String.valueOf(word.charAt(i));
            g.text(font, letter, x, dy, color, false);
            x += font.width(letter) + tracking;
        }
    }

    private static int fade(int color, float alpha) {
        int a = Math.round((color >>> 24) * Math.max(0f, Math.min(1f, alpha)));
        return a << 24 | (color & 0xFFFFFF);
    }
}
