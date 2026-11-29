package vanita.client.impl.gui.splash;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.util.render.Shapes;

/** Small line icons for the title screen's tiles, drawn anti-aliased from masks. Render thread. */
final class MenuIcons {
    private MenuIcons() {}

    /** Draws the icon for {@code role}, {@code size} GUI units across and centred on ({@code cx}, {@code cy}). */
    static void draw(GuiGraphicsExtractor g, TitleLayout.Role role, float cx, float cy, float size, int color) {
        Shapes.Mask mask = switch (role) {
            case SINGLEPLAYER -> MenuIcons::person;
            case MULTIPLAYER, REALMS -> MenuIcons::globe;
            case ALTS -> MenuIcons::people;
            case OPTIONS -> MenuIcons::gear;
            case QUIT -> MenuIcons::power;
            default -> null;
        };
        if (mask == null) return;
        Shapes.mask(g, "menu_icon_" + role.name().toLowerCase(java.util.Locale.ROOT), cx - size / 2f, cy - size / 2f, size, size, mask, color);
    }

    /** A head and shoulders centred on ({@code cx}, {@code cy}) at scale {@code s}; v runs down. */
    private static boolean figure(double u, double v, double cx, double cy, double s) {
        double hx = (u - cx) / s, hy = (v - cy) / s;
        if (Math.hypot(hx, hy + 0.22) < 0.17) return true;
        double bx = hx / 0.36, by = (hy - 0.42) / 0.40;
        return hy < 0.40 && bx * bx + by * by < 1;
    }

    private static boolean person(double u, double v) {
        return figure(u, v, 0.5, 0.5, 1.0);
    }

    private static boolean people(double u, double v) {
        // The one behind is cut away around the one in front, so they read as two.
        boolean front = figure(u, v, 0.40, 0.54, 0.86);
        if (front) return true;
        boolean gap = figure(u, v, 0.40, 0.54, 1.02);
        return !gap && figure(u, v, 0.66, 0.46, 0.76);
    }

    private static boolean globe(double u, double v) {
        double x = u - 0.5, y = v - 0.5, d = Math.hypot(x, y);
        if (d > 0.46) return false;
        if (d > 0.38) return true;
        double ex = x / 0.18, ey = y / 0.42;
        double e = ex * ex + ey * ey;
        boolean meridian = e > 0.70 && e < 1.0 || Math.abs(x) < 0.035;
        boolean equator = Math.abs(y) < 0.035;
        boolean parallels = Math.abs(Math.abs(y) - 0.2) < 0.03;
        return meridian || equator || parallels;
    }

    private static boolean gear(double u, double v) {
        double x = u - 0.5, y = v - 0.5, d = Math.hypot(x, y);
        double a = Math.atan2(y, x);
        double outer = Math.cos(a * 8) > 0.25 ? 0.47 : 0.36;
        return d < outer && d > 0.15;
    }

    private static boolean power(double u, double v) {
        double x = u - 0.5, y = v - 0.5, d = Math.hypot(x, y);
        boolean bar = Math.abs(x) < 0.055 && v > 0.04 && v < 0.52;
        if (bar) return true;
        if (d < 0.32 || d > 0.42) return false;
        // A gap at the top for the bar.
        double fromUp = Math.abs(Math.atan2(x, -y));
        return fromUp > 0.62;
    }
}
