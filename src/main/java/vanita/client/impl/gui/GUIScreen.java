package vanita.client.impl.gui;

import lombok.Getter;
import lombok.Setter;
import vanita.client.impl.gui.splash.MenuTheme;
import vanita.client.impl.gui.splash.MenuThemeStore;
import vanita.client.impl.gui.splash.VanitaMenus;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.Sounds;
import vanita.client.impl.gui.configs.ConfigPage;
import vanita.client.impl.gui.settings.ModuleButton;
import vanita.client.impl.gui.games.GamesPage;
import vanita.client.impl.gui.hud.HudEditorPage;
import vanita.client.impl.gui.seedmap.SeedMapPage;
import vanita.client.impl.gui.themes.ThemesPage;
import vanita.client.impl.gui.teams.TeamsPage;
import vanita.client.impl.gui.spotify.PageTransition;
import vanita.client.impl.gui.spotify.PageTransition.Page;
import vanita.client.impl.gui.spotify.SpotifyPage;
import vanita.client.impl.util.animation.Anim;
import vanita.client.impl.util.models.Timer;
import vanita.client.impl.util.render.RenderUtil;
import vanita.client.impl.util.render.Shapes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import com.mojang.blaze3d.platform.InputConstants;

public class GUIScreen extends Screen {

    private static GUIScreen INSTANCE;
    public final ArrayList<Frame> frames = new ArrayList<>();
    private boolean flag = false;
    private final Timer timer = new Timer();
    @Setter
    @Getter
    private static Color colorClipboard = null;
    private final Minecraft mc = Minecraft.getInstance();
    private boolean searchActive = false;

    /** The search box takes the keyboard, so NoSlow GuiMove leaves the movement keys alone. */
    public boolean typing() {
        return searchActive
                || (pages.onSpotify() && spotifyPage != null && spotifyPage.typing())
                || (pages.page() == Page.SEEDMAP && seedMapPage != null && seedMapPage.typing())
                || (pages.page() == Page.GAMES && gamesPage != null && gamesPage.typing())
                || (pages.page() == Page.CONFIGS && configPage != null && configPage.typing())
                || (pages.page() == Page.TEAMS && teamsPage != null && teamsPage.typing());
    }
    private String searchQuery = "";

    private final Anim screenAnim = new Anim(0f);
    private boolean closing = false;
    /** The AntiCheat mode changed the shown modules: the columns are rebuilt at the next frame. */
    private volatile boolean modulesChanged;
    /** FarmModules as the columns were last built: a change rebuilds them and centres them again. */
    private boolean farmShown;
    /** Which page shows, and the slide between them; kept while the GUI is closed. */
    private final PageTransition pages = new PageTransition(System::currentTimeMillis);
    private SpotifyPage spotifyPage;
    private SeedMapPage seedMapPage;
    private ThemesPage themesPage;
    private GamesPage gamesPage;
    private ConfigPage configPage;
    private TeamsPage teamsPage;
    /** The pages the bar at the top leads to, in its order, and their names on it. */
    private static final Page[] TABS = {Page.MODULES, Page.CONFIGS, Page.GAMES, Page.HUDEDITOR, Page.SEEDMAP, Page.THEMES, Page.SPOTIFY};
    private static final String[] TAB_NAMES = {"Modules", "Config", "Games", "HudEditor", "SeedMap", "Themes", "Spotify"};
    private static final int BAR_Y = 3;
    private static final int BAR_PAD = 2;
    private static final int TAB_PAD = 4;
    private static final int TAB_GAP = 2;

    private GUIScreen() {
        super(Component.literal("GUIModule"));
        load();
        // Not rebuilt in the listener: the switch comes from a click while the frames are being walked.
        Manager.MODULE.onProfileChange(() -> modulesChanged = true);
    }

    private int frameWidth() {
        return GUI.INSTANCE.columnWidth() + 4;
    }

    private int screenWidth() {
        return mc.getWindow().getGuiScaledWidth();
    }

    private static int gui(double screen) {
        return (int) screen;
    }

    public static GUIScreen getInstance() {
        if (INSTANCE == null) INSTANCE = new GUIScreen();
        return INSTANCE;
    }

    /** The Spotify page shows (or is sliding in). */
    public boolean onSpotifyPage() {
        return pages.onSpotify();
    }

    private SpotifyPage spotifyPage() {
        if (spotifyPage == null) spotifyPage = new SpotifyPage();
        return spotifyPage;
    }

    /** The HUD editor page shows (or is sliding in). */
    public boolean onHudEditorPage() {
        return pages.page() == Page.HUDEDITOR;
    }

    private SeedMapPage seedMapPage() {
        if (seedMapPage == null) seedMapPage = new SeedMapPage();
        return seedMapPage;
    }

    private ThemesPage themesPage() {
        if (themesPage == null) themesPage = new ThemesPage();
        return themesPage;
    }

    private GamesPage gamesPage() {
        if (gamesPage == null) gamesPage = new GamesPage();
        return gamesPage;
    }

    private ConfigPage configPage() {
        if (configPage == null) configPage = new ConfigPage();
        return configPage;
    }

    private TeamsPage teamsPage() {
        if (teamsPage == null) teamsPage = new TeamsPage();
        return teamsPage;
    }

    /** Opens on the dedicated Teams & party page. */
    public void showTeams() {
        closeSearch();
        pages.go(Page.TEAMS);
    }

    /** {@code .config}: the next time the GUI shows, it shows the configs. */
    public void showConfigs() {
        closeSearch();
        configPage().refresh();
        pages.go(Page.CONFIGS);
    }

    /** An online match: the GUI shows it the next time it opens (or now, when open). */
    public void showOnlineGame() {
        closeSearch();
        gamesPage().showOnlineMatch();
        pages.jump(Page.GAMES);
    }

    /** The games page shows (or is sliding in). */
    public boolean onGamesPage() {
        return pages.page() == Page.GAMES;
    }

    /** Leaves the module search, as turning to another page does. */
    private void closeSearch() {
        if (!searchActive) return;
        searchActive = false;
        searchQuery = "";
        applySearch();
    }

    /**
     * Turns to {@code target}, letting the page being left go first: SeedMap and the HUD editor drop what they hold,
     * a game being played waits, and a confirmation armed on the configs does not outlive them.
     */
    private void switchTo(Page target) {
        Page from = pages.page();
        if (from == target) return;
        switch (from) {
            case SEEDMAP -> seedMapPage().leave();
            case HUDEDITOR -> HudEditorPage.getInstance().leave();
            case GAMES -> {
                if (gamesPage != null) gamesPage.leave();
            }
            case CONFIGS -> {
                if (configPage != null) configPage.reset();
            }
            default -> {
            }
        }
        closeSearch();
        if (target == Page.CONFIGS) configPage().refresh();
        pages.go(target);
    }

    /** As tall as a module row, so the text sits where the GUI's own rows put it. */
    private static int tabHeight() {
        return GUI.INSTANCE.rowHeight();
    }

    private static int tabWidth(int tab) {
        return Manager.FONT.width(TAB_NAMES[tab]) + TAB_PAD * 2;
    }

    private static int barWidth() {
        int width = BAR_PAD * 2 + TAB_GAP * (TABS.length - 1);
        for (int i = 0; i < TABS.length; i++) width += tabWidth(i);
        return width;
    }

    /**
     * Whether the tab bar covers any of the span from {@code left} to {@code right}, from the top down to
     * {@link #barBottom}: only while the GUI shows, and not on the HUD editor, where the elements are placed.
     */
    public boolean tabsCover(float left, float right, int screenWidth) {
        if (pages.page() == Page.HUDEDITOR) return false;
        float barLeft = (screenWidth - barWidth()) / 2f;
        return right > barLeft && left < barLeft + barWidth();
    }

    /** The bottom of the bar at the top, which the search bar and the HUD elements under it sit below. */
    public static int barBottom() {
        return BAR_Y + tabHeight() + BAR_PAD * 2;
    }

    /** The tab under the mouse, or -1. */
    private static int tabAt(double mouseX, double mouseY, int screenWidth) {
        int y = BAR_Y + BAR_PAD;
        if (mouseY < y || mouseY >= y + tabHeight()) return -1;
        int x = (screenWidth - barWidth()) / 2 + BAR_PAD;
        for (int i = 0; i < TABS.length; i++) {
            int w = tabWidth(i);
            if (mouseX >= x && mouseX < x + w) return i;
            x += w + TAB_GAP;
        }
        return -1;
    }

    /** The bar in the middle of the top that leads to every page, the one shown lit. */
    private void renderTabBar(GuiGraphicsExtractor g, int mouseX, int mouseY, int alpha) {
        float a = alpha / 255f;
        int barX = (g.guiWidth() - barWidth()) / 2;
        Color theme = GUI.INSTANCE.theme.get();
        Shapes.rounded(g, barX, BAR_Y, barX + barWidth(), barBottom(), 4, new Color(0, 0, 0, (int) (150 * a)).getRGB());
        int hovered = tabAt(mouseX, mouseY, g.guiWidth());
        int y = BAR_Y + BAR_PAD;
        int h = tabHeight();
        int to = tabIndex(pages.page());
        int from = pages.moving() ? tabIndex(pages.previous()) : to;
        float slide = pages.eased();
        if (from >= 0 || to >= 0) {
            // One highlight that slides (and stretches) from the old tab to the new one; it fades in or out when
            // either page has no tab.
            int start = from >= 0 ? from : to;
            int end = to >= 0 ? to : from;
            float left = tabX(start, barX) + (tabX(end, barX) - tabX(start, barX)) * slide;
            float right = tabX(start, barX) + tabWidth(start)
                    + (tabX(end, barX) + tabWidth(end) - tabX(start, barX) - tabWidth(start)) * slide;
            float shown = to >= 0 && from >= 0 ? 1f : to >= 0 ? slide : 1f - slide;
            Shapes.rounded(g, left, y, right, y + h, 3,
                    new Color(theme.getRed(), theme.getGreen(), theme.getBlue(), (int) (200 * a * shown)).getRGB());
        }
        int x = barX + BAR_PAD;
        for (int i = 0; i < TABS.length; i++) {
            int w = tabWidth(i);
            // How lit the tab is: the new one lights up as the old one goes out.
            float lit = i == to ? (from == to ? 1f : slide) : i == from ? 1f - slide : 0f;
            boolean hover = hovered == i;
            if (hover && lit < 0.5f) {
                Shapes.rounded(g, x, y, x + w, y + h, 3, new Color(255, 255, 255, (int) (35 * a)).getRGB());
            }
            int text = new Color(255, 255, 255, (int) ((190 + 65 * Math.max(lit, hover ? 1f : 0f)) * a)).getRGB();
            Manager.FONT.draw(g, TAB_NAMES[i], x + TAB_PAD, y + GUI.INSTANCE.getTextOffset(), text, true);
            x += w + TAB_GAP;
        }
    }

    /** {@code alpha} at the opacity {@code page} is drawn with. */
    private int pageAlpha(Page page, int alpha) {
        return Math.round(alpha * pages.alpha(page));
    }

    /** The tab of {@code page}, or -1 when it has none. */
    private static int tabIndex(Page page) {
        for (int i = 0; i < TABS.length; i++) if (TABS[i] == page) return i;
        return -1;
    }

    /** The left of tab {@code tab}, the bar starting at {@code barX}. */
    private static int tabX(int tab, int barX) {
        int x = barX + BAR_PAD;
        for (int i = 0; i < tab; i++) x += tabWidth(i) + TAB_GAP;
        return x;
    }

    public void recenter() {
        if (frames.isEmpty()) return;
        int frameWidth = frameWidth();
        int count = frames.size();
        int totalWidth = count * frameWidth + Math.max(0, count - 1) * 3;
        int x = (screenWidth() - totalWidth) / 2;
        if (x < 5) x = 5;
        for (Frame frame : frames) {
            frame.setVisible(true);
            frame.setX(x);
            frame.setY(50);
            x += frameWidth + 3;
        }
    }

    /**
     * Rebuilds the columns for the shown set and keeps each one as it was: where it sits, whether it is open, its
     * scroll and which modules are expanded, by name (a module has the same name in both sets).
     */
    private void reloadKeepingLayout() {
        java.util.List<Frame> previous = new ArrayList<>(frames);
        load();
        for (Frame frame : frames) {
            for (Frame old : previous) {
                if (!old.getName().equals(frame.getName())) continue;
                frame.setX(old.getX());
                frame.setY(old.getY());
                frame.open = old.open;
                frame.setScrollOffset(old.getScrollOffset());
                java.util.Set<String> expanded = new java.util.HashSet<>();
                for (ModuleButton button : old.getModules()) if (button.isOpen()) expanded.add(button.getName());
                for (ModuleButton button : frame.getModules()) if (expanded.contains(button.getName())) button.setOpen(true);
            }
        }
    }

    private void load() {
        frames.clear();
        farmShown = GUI.INSTANCE != null && GUI.INSTANCE.farmModules.get();
        int frameWidth = frameWidth();
        java.util.List<Module.Category> categories = new java.util.ArrayList<>();
        for (Module.Category category : Module.Category.values()) {
            if (category == Module.Category.HUD) continue;
            if (category == Module.Category.FARM) continue;
            categories.add(category);
        }
        // Farm sits after the last column rather than in alphabetical order.
        if (farmShown) categories.add(Module.Category.FARM);
        int count = categories.size();
        int totalWidth = count * frameWidth + Math.max(0, count - 1) * 3;
        int x = (screenWidth() - totalWidth) / 2;
        if (x < 5) x = 5;
        for (Module.Category category : categories) {
            Frame frame = new Frame(category, x, 50);
            frame.setVisible(true);
            frames.add(frame);
            x += frameWidth + 3;
        }
    }

    @Override
    public void onClose() {
        if (closing) return;
        closing = true;
        Sounds.trigger(Sounds.Event.GUI_CLOSE);
        searchActive = false;
        searchQuery = "";
        applySearch();
        if (configPage != null) configPage.reset();
    }

    /**
     * Opening the GUI again on the configs page lists the files again: they may have changed meanwhile.
     * SDL only sends typed characters while text input is on; vanilla turns it on just for a focused EditBox. Gui.setScreen turns it off again.
     */
    @Override
    public void added() {
        super.added();
        Minecraft.getInstance().textInputManager().startTextInput(this);
        for (Frame frame : frames) frame.setVisible(true);
        if (pages.page() == Page.CONFIGS && configPage != null) configPage.refresh();
    }

    /** However the GUI went away, a confirmation armed on the configs page does not outlive it. */
    @Override
    public void removed() {
        super.removed();
        if (configPage != null) configPage.reset();
        if (themesPage != null) themesPage.reset();
    }

    private void finishClose() {
        closing = false;
        screenAnim.set(0f);
        HudEditorPage.getInstance().leave();
        if (gamesPage != null) gamesPage.leave();
        Screen back = mc.level == null ? behind : null;
        behind = null;
        // With no world, closing goes back to the menu it was opened over instead of a new title screen.
        if (back != null) mc.gui.setScreen(back);
        else super.onClose();
        if (GUI.INSTANCE.isEnabled()) GUI.INSTANCE.toggle();
    }

    /** The menu the GUI was opened over with no world (the title screen): drawn behind it, and back to it on close. */
    private Screen behind;
    /** The menu theme {@link #behind} was last laid out in. */
    private MenuTheme behindTheme;

    /** GUI.onEnable: the screen open when the GUI opens; kept only when there is no world behind it. */
    public void openOver(Screen screen) {
        behind = mc.level == null && screen != this ? screen : null;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        if (mc.level == null && behind != null) {
            // No world to show through: the menu is drawn behind instead of a black screen, with the mouse off it.
            // A new size, or a new menu theme with its own layout: the menu lays itself out again.
            MenuTheme theme = MenuThemeStore.active();
            if (behind.width != graphics.guiWidth() || behind.height != graphics.guiHeight() || theme != behindTheme) {
                behindTheme = theme;
                behind.init(graphics.guiWidth(), graphics.guiHeight());
            }
            // In the menu's own style: its buttons, backdrop and theme, as when it is open alone.
            VanitaMenus.begin(behind);
            try {
                behind.extractBackground(graphics, -1, -1, a);
                behind.extractRenderState(graphics, -1, -1, a);
            } finally {
                VanitaMenus.end();
            }
            graphics.nextStratum();
            if (GUI.INSTANCE.blur.get()) {
                mc.options.menuBackgroundBlurriness().set(5);
                graphics.blurBeforeThisStratum();
            }
            return;
        }
        if (mc.level != null && GUI.INSTANCE.blur.get()) {
            mc.options.menuBackgroundBlurriness().set(5);
            graphics.blurBeforeThisStratum();
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        float fade = screenAnim.to(closing ? 0f : 1f, 20f);
        int alpha = (int) (255 * fade);
        if (GUI.INSTANCE.darken.get()) {
            int darkAlpha = (int) (GUI.INSTANCE.darkenStrength.getInt() * fade);
            RenderUtil.rect(graphics, 0, 0, graphics.guiWidth(), graphics.guiHeight(), new Color(0, 0, 0, darkAlpha).getRGB());
        }
        Color grad = GUI.INSTANCE.backgroundGradient.get();
        RenderUtil.verticalGradient(graphics, 0, 0, graphics.guiWidth(), graphics.guiHeight(),
                new Color(0, 0, 0, 0),
                new Color(grad.getRed(), grad.getGreen(), grad.getBlue(), (int) (grad.getAlpha() * fade)));
        if (timer.passedMs(500)) {
            flag = !flag;
            timer.reset();
        }
        if (modulesChanged) {
            modulesChanged = false;
            reloadKeepingLayout();
            applySearch();
        }
        if (GUI.INSTANCE.farmModules.get() != farmShown) {
            load();
            applySearch();
            recenter();
        }
        if (GUI.INSTANCE.recenter.get()) {
            GUI.INSTANCE.recenter.setValue(false);
            recenter();
        }
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        // Only the page being left and the one coming in are drawn, each at its own opacity and slide.
        if (pages.visible(Page.HUDEDITOR)) {
            float shift = pages.offset(Page.HUDEDITOR, width);
            graphics.pose().pushMatrix();
            graphics.pose().translate(shift, 0);
            HudEditorPage.getInstance().render(graphics, Math.round(mouseX - shift), mouseY, delta, pageAlpha(Page.HUDEDITOR, alpha));
            graphics.pose().popMatrix();
        }
        if (pages.visible(Page.SEEDMAP)) {
            float shift = pages.offset(Page.SEEDMAP, width);
            graphics.pose().pushMatrix();
            graphics.pose().translate(shift, 0);
            seedMapPage().render(graphics, Math.round(mouseX - shift), mouseY, pageAlpha(Page.SEEDMAP, alpha));
            graphics.pose().popMatrix();
        }
        if (pages.visible(Page.THEMES)) {
            float shift = pages.offset(Page.THEMES, width);
            graphics.pose().pushMatrix();
            graphics.pose().translate(shift, 0);
            themesPage().render(graphics, Math.round(mouseX - shift), mouseY, pageAlpha(Page.THEMES, alpha));
            graphics.pose().popMatrix();
        }
        if (pages.visible(Page.MODULES)) {
            float shift = pages.offset(Page.MODULES, width);
            int modulesAlpha = pageAlpha(Page.MODULES, alpha);
            graphics.pose().pushMatrix();
            graphics.pose().translate(shift, 0);
            int mx = gui(mouseX - shift);
            int my = gui(mouseY);
            for (Frame frame : frames) {
                if (!frame.isVisible()) continue;
                frame.render(graphics, mx, my, delta, modulesAlpha);
            }
            renderSearchHint(graphics, modulesAlpha);
            if (searchActive) renderSearchBar(graphics, modulesAlpha);
            graphics.pose().popMatrix();
        }
        if (pages.visible(Page.GAMES)) {
            float shift = pages.offset(Page.GAMES, width);
            graphics.pose().pushMatrix();
            graphics.pose().translate(shift, 0);
            boolean live = pages.page() == Page.GAMES && !pages.moving() && !closing;
            gamesPage().render(graphics, Math.round(mouseX - shift), mouseY, pageAlpha(Page.GAMES, alpha), live);
            graphics.pose().popMatrix();
        }
        if (pages.visible(Page.CONFIGS)) {
            float shift = pages.offset(Page.CONFIGS, width);
            graphics.pose().pushMatrix();
            graphics.pose().translate(shift, 0);
            configPage().render(graphics, Math.round(mouseX - shift), mouseY, pageAlpha(Page.CONFIGS, alpha));
            graphics.pose().popMatrix();
        }
        if (pages.visible(Page.TEAMS)) {
            float shift = pages.offset(Page.TEAMS, width);
            graphics.pose().pushMatrix();
            graphics.pose().translate(shift, 0);
            teamsPage().render(graphics, Math.round(mouseX - shift), mouseY, pageAlpha(Page.TEAMS, alpha));
            graphics.pose().popMatrix();
        }
        if (pages.visible(Page.SPOTIFY)) {
            float shift = pages.offset(Page.SPOTIFY, width);
            graphics.pose().pushMatrix();
            graphics.pose().translate(shift, 0);
            spotifyPage().render(graphics, Math.round(mouseX - shift), mouseY, pageAlpha(Page.SPOTIFY, alpha));
            graphics.pose().popMatrix();
        }
        renderTabBar(graphics, mouseX, mouseY, alpha);
        if (closing && fade <= 0.01f) finishClose();
    }

    private void renderSearchHint(GuiGraphicsExtractor context, int alpha) {
        if (searchActive) return;
        int color = new Color(100, 100, 100, alpha).getRGB();
        int textY = context.guiHeight() - Manager.FONT.height() - 2;
        Manager.FONT.draw(context, "Ctrl + F: Search | Ctrl + R: Recenter", 2, textY, color, true);
    }

    private void renderSearchBar(GuiGraphicsExtractor context, int alpha) {
        int barW = 180;
        int barH = GUI.INSTANCE.rowHeight();
        int barX = (context.guiWidth() - barW) / 2;
        int barY = barBottom() + 3;
        Color theme = GUI.INSTANCE.theme.get();
        RenderUtil.rect(context, barX - 1, barY - 1, barX + barW + 1, barY + barH + 1,
                new Color(theme.getRed(), theme.getGreen(), theme.getBlue(), (int) (theme.getAlpha() * (alpha / 255f))).getRGB());
        RenderUtil.rect(context, barX, barY, barX + barW, barY + barH, new Color(0, 0, 0, (int) (200 * (alpha / 255f))).getRGB());
        String display = searchQuery + (flag ? "_" : "");
        Manager.FONT.draw(context, display, barX + 3, barY + GUI.INSTANCE.getTextOffset(), new Color(255, 255, 255, alpha).getRGB(), true);
        if (searchQuery.isEmpty()) {
            Manager.FONT.draw(context, "search...", barX + 3, barY + GUI.INSTANCE.getTextOffset(), new Color(120, 120, 120, alpha).getRGB(), true);
        }
    }

    private void applySearch() {
        for (Frame frame : frames) frame.setSearchQuery(searchQuery);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (closing) return true;
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (pages.moving()) return true;
        int tab = tabAt(mouseX, mouseY, mc.getWindow().getGuiScaledWidth());
        if (tab >= 0) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) switchTo(TABS[tab]);
            return true;
        }
        if (pages.page() == Page.SEEDMAP) {
            seedMapPage().mouseClicked(mouseX, mouseY, button);
            return true;
        }
        if (pages.page() == Page.THEMES) {
            themesPage().mouseClicked(mouseX, mouseY, button);
            return true;
        }
        if (pages.onSpotify()) {
            spotifyPage().mouseClicked(mouseX, mouseY, button);
            return true;
        }
        if (pages.page() == Page.GAMES) {
            gamesPage().mouseClicked(mouseX, mouseY, button);
            return true;
        }
        if (onHudEditorPage()) {
            HudEditorPage.getInstance().mouseClicked(mouseX, mouseY, button);
            return true;
        }
        if (pages.page() == Page.CONFIGS) {
            configPage().mouseClicked(mouseX, mouseY, button);
            return true;
        }
        if (pages.page() == Page.TEAMS) {
            teamsPage().mouseClicked(mouseX, mouseY, button);
            return true;
        }
        for (Frame frame : frames) {
            if (!frame.isVisible()) continue;
            frame.mouseClicked(gui(mouseX), gui(mouseY), button);
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (pages.page() == Page.SEEDMAP) {
            seedMapPage().mouseReleased(event.x(), event.y());
            return true;
        }
        if (pages.page() == Page.THEMES) {
            themesPage().mouseReleased(event.x(), event.y());
            return true;
        }
        if (pages.onSpotify()) {
            spotifyPage().mouseReleased(event.x());
            return true;
        }
        if (pages.page() == Page.GAMES) return true;
        if (pages.page() == Page.CONFIGS) return true;
        if (onHudEditorPage()) {
            HudEditorPage.getInstance().mouseReleased(event.x(), event.y(), event.button());
            return true;
        }
        for (Frame frame : frames) frame.mouseReleased(gui(event.x()), gui(event.y()), event.button());
        return super.mouseReleased(event);
    }

    private boolean anyFrameBindingOrTyping() {
        for (Frame frame : frames) {
            if (frame.isBindingOrTyping()) return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        boolean ctrl = InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
        // Escape on a page goes back to the modules; the bar at the top is the only way to the others.
        boolean escape = keyCode == InputConstants.KEY_ESCAPE;
        if (pages.page() == Page.THEMES) {
            if (themesPage().keyPressed(keyCode)) return true;
            if (escape) {
                switchTo(Page.MODULES);
                return true;
            }
            return super.keyPressed(event);
        }
        if (pages.page() == Page.SEEDMAP) {
            if (seedMapPage().keyPressed(keyCode, ctrl)) return true;
            if (escape) {
                switchTo(Page.MODULES);
                return true;
            }
            return super.keyPressed(event);
        }
        if (pages.onSpotify()) {
            if (spotifyPage().keyPressed(keyCode, ctrl)) return true;
            if (escape) {
                switchTo(Page.MODULES);
                return true;
            }
            return super.keyPressed(event);
        }
        if (pages.page() == Page.GAMES) {
            if (gamesPage().keyPressed(keyCode)) return true;
            if (escape) {
                switchTo(Page.MODULES);
                return true;
            }
            return super.keyPressed(event);
        }
        if (onHudEditorPage()) {
            if (escape) {
                switchTo(Page.MODULES);
                return true;
            }
            HudEditorPage.getInstance().keyPressed(keyCode);
            return super.keyPressed(event);
        }
        if (pages.page() == Page.CONFIGS) {
            if (configPage().keyPressed(keyCode, ctrl)) return true;
            if (escape) {
                switchTo(Page.MODULES);
                return true;
            }
            return super.keyPressed(event);
        }
        if (pages.page() == Page.TEAMS) {
            if (teamsPage().keyPressed(keyCode, ctrl)) return true;
            if (escape) {
                switchTo(Page.MODULES);
                return true;
            }
            return super.keyPressed(event);
        }
        if (keyCode == InputConstants.KEY_F && ctrl) {
            searchActive = !searchActive;
            if (!searchActive) {
                searchQuery = "";
                applySearch();
            }
            return true;
        }
        if (keyCode == InputConstants.KEY_R && ctrl) {
            recenter();
            return true;
        }
        if (searchActive) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                searchActive = false;
                searchQuery = "";
                applySearch();
                return true;
            }
            if (keyCode == InputConstants.KEY_BACKSPACE && !searchQuery.isEmpty()) {
                searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
                applySearch();
                return true;
            }
            return true;
        }

        for (Frame frame : frames) {
            if (frame.isOpen()) frame.onKeyPressed(keyCode);
        }
        if (anyFrameBindingOrTyping()) return true;

        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (pages.page() == Page.SEEDMAP || pages.page() == Page.GAMES || pages.page() == Page.CONFIGS
                || pages.page() == Page.THEMES) return super.keyReleased(event);
        if (onHudEditorPage()) {
            HudEditorPage.getInstance().keyReleased(event.key());
            return super.keyReleased(event);
        }
        for (Frame frame : frames) frame.keyReleased(event.key());
        return super.keyReleased(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (pages.page() == Page.THEMES) return true;
        if (pages.page() == Page.SEEDMAP) {
            seedMapPage().charTyped((char) event.codepoint());
            return true;
        }
        if (pages.onSpotify()) {
            spotifyPage().charTyped((char) event.codepoint());
            return true;
        }
        if (pages.page() == Page.GAMES) {
            if (gamesPage().charTyped((char) event.codepoint())) return true;
            return true;
        }
        if (onHudEditorPage()) {
            HudEditorPage.getInstance().charTyped((char) event.codepoint());
            return true;
        }
        if (pages.page() == Page.CONFIGS) {
            configPage().charTyped((char) event.codepoint());
            return true;
        }
        if (pages.page() == Page.TEAMS) {
            teamsPage().charTyped((char) event.codepoint());
            return true;
        }
        if (searchActive) {
            char c = (char) event.codepoint();
            if (c >= 32 && c < 127) {
                searchQuery += c;
                applySearch();
            }
            return true;
        }
        for (Frame frame : frames) frame.charTyped((char) event.codepoint(), 0);
        return super.charTyped(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (pages.page() == Page.SEEDMAP) {
            seedMapPage().mouseScrolled(mouseX, mouseY, vertical);
            return true;
        }
        if (pages.page() == Page.THEMES) {
            themesPage().mouseScrolled(mouseX, mouseY, vertical);
            return true;
        }
        if (pages.onSpotify()) {
            spotifyPage().mouseScrolled(mouseX, mouseY, vertical);
            return true;
        }
        if (pages.page() == Page.GAMES) {
            gamesPage().mouseScrolled(vertical);
            return true;
        }
        if (onHudEditorPage()) {
            HudEditorPage.getInstance().mouseScrolled(mouseX, mouseY, vertical);
            return true;
        }
        if (pages.page() == Page.CONFIGS) {
            configPage().mouseScrolled(mouseX, mouseY, vertical);
            return true;
        }
        if (pages.page() == Page.TEAMS) {
            teamsPage().mouseScrolled(mouseX, mouseY, vertical);
            return true;
        }
        for (Frame frame : frames) {
            if (frame.isVisible()) frame.mouseScrolled(mouseX, mouseY, vertical);
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    public String getSym() {
        return flag ? "_" : "";
    }
}
