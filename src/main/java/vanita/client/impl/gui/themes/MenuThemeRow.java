package vanita.client.impl.gui.themes;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2fStack;
import vanita.client.impl.gui.splash.MenuBackdrops;
import vanita.client.impl.gui.splash.MenuPalette;
import vanita.client.impl.gui.splash.MenuTheme;
import vanita.client.impl.gui.splash.MenuThemeStore;
import vanita.client.impl.gui.splash.TitleLayout;

/** Minecraft's menu themes, each card a live preview of its title screen. */
final class MenuThemeRow extends WheelRow {
    /** The virtual screen a card's preview is laid out on. */
    private static final int VIRTUAL_W = 480, VIRTUAL_H = 300;
    private static final MenuTheme[] THEMES = MenuTheme.values();

    MenuThemeRow() {
        super(THEMES.length, MenuThemeStore.active().ordinal());
    }

    @Override String heading() { return "Menu"; }
    @Override int count() { return THEMES.length; }
    @Override String name(int i) { return THEMES[i].getDisplayName(); }
    @Override String description(int i) { return THEMES[i].description(); }
    @Override boolean inUse(int i) { return THEMES[i] == MenuThemeStore.active(); }
    @Override int accent(int i) { return THEMES[i].palette().accent(); }
    @Override void apply(int i) { MenuThemeStore.set(THEMES[i]); }

    @Override
    void face(GuiGraphicsExtractor g, int i, boolean middle, float alpha) {
        MenuTheme theme = THEMES[i];
        MenuPalette p = theme.palette();
        if (!MenuBackdrops.draw(g, theme, 0, 0, CARD_W, CARD_H, middle ? 1f : 0.35f,
                CARD_W / 2f, 40, 14, false, alpha)) {
            g.fillGradient(0, 0, CARD_W, CARD_H, fade(p.skyTop(), alpha), fade(p.skyBottom(), alpha));
        }
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.scale(CARD_W / (float) VIRTUAL_W, CARD_H / (float) VIRTUAL_H);
        TitleLayout.preview(g, theme, VIRTUAL_W, VIRTUAL_H, alpha);
        pose.popMatrix();
    }
}
