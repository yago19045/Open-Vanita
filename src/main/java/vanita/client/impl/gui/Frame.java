package vanita.client.impl.gui;

import com.mojang.blaze3d.platform.InputConstants;
import lombok.Getter;
import lombok.Setter;
import vanita.client.impl.gui.paint.GuiPainter;
import vanita.client.impl.gui.settings.Button;
import vanita.client.impl.gui.settings.ModuleButton;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.theme.ClientThemeStore;
import vanita.client.impl.util.animation.Anim;
import vanita.client.impl.util.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;

public class Frame {

    @Getter
    private final String name;
    @Setter
    @Getter
    private int x;
    @Setter
    @Getter
    private int y;
    private int x2;
    private int y2;
    private float itemHeight;
    @Getter
    public boolean open;
    public boolean drag;
    @Setter
    @Getter
    private boolean visible = true;
    private String searchQuery = "";

    @Getter
    private final ArrayList<ModuleButton> modules = new ArrayList<>();
    @Setter
    @Getter
    private float scrollOffset = 0f;

    private final Anim openAnim = new Anim(0f);
    private final Anim scrollAnim = new Anim(0f);

    public Frame(Module.Category category, int x, int y) {
        this.name = category.getName();
        this.x = x;
        this.y = y;
        this.open = true;
        for (Module module : Manager.MODULE.getModulesByCategory(category))
            this.modules.add(new ModuleButton(module));
        this.modules.sort(Comparator.comparing(Button::getName, String.CASE_INSENSITIVE_ORDER));
    }

    public void setSearchQuery(String query) {
        this.searchQuery = query == null ? "" : query;
    }

    private boolean isSearching() {
        return !searchQuery.isEmpty();
    }

    private boolean matchesSearch(ModuleButton b) {
        return b.getName().toLowerCase(java.util.Locale.ROOT).contains(searchQuery.toLowerCase(java.util.Locale.ROOT));
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, int alpha) {
        drag(mouseX, mouseY);
        boolean searching = isSearching();
        Color theme = GUI.INSTANCE.theme.get();

        float fullH = contentHeight();
        if (searching && fullH == 0) return;

        float factor = openAnim.to((open || searching) ? 1f : 0f, 25f);
        float visibleModuleHeight = visibleHeight(fullH, screenHeight());
        // Closing a module or a search shrinks the list: the scroll must not stay past its end.
        scrollOffset = Math.max(0, Math.min(scrollOffset, fullH - visibleModuleHeight));
        float animatedHeight = visibleModuleHeight * factor;
        float drawScroll = scrollAnim.to(scrollOffset, 30f);

        GuiPainter painter = ClientThemeStore.active().painter();
        float bottom = getY() + getHeight() + 2 + animatedHeight;
        if (!painter.frame(context, getX(), getY(), getX() + getWidth(), getY() + getHeight(), bottom, name,
                GUI.INSTANCE.showCount.get() ? modules.size() : -1, y + GUI.INSTANCE.getTextOffset(), alpha)) {
            RenderUtil.rect(context,
                    getX() + (GUI.INSTANCE.outline.get() ? -1 : 0), getY(),
                    getX() + getWidth() + (GUI.INSTANCE.outline.get() ? 1 : 0),
                    getY() + getHeight() + 2 + (GUI.INSTANCE.outline.get() ? 1 : 0) + animatedHeight,
                    scaled(GUI.INSTANCE.categoryBackground.get(), alpha));

            GUI.accent(context, getX(), getY(), getX() + getWidth(), getY() + getHeight(),
                    (int) (theme.getAlpha() * (alpha / 255f)));

            drawString(context, name, x + 2, y + GUI.INSTANCE.getTextOffset(), new Color(255, 255, 255, alpha).getRGB());

            if (GUI.INSTANCE.showCount.get()) {
                int gray = new Color(170, 170, 170, alpha).getRGB();
                int white = new Color(255, 255, 255, alpha).getRGB();
                int bracketColor = gray;
                int numberColor = white;
                String leftBracket = "[";
                String numberText = Integer.toString(modules.size());
                String rightBracket = "]";
                float totalWidth = Manager.FONT.width(leftBracket) + Manager.FONT.width(numberText) + Manager.FONT.width(rightBracket);
                float cx = getX() + getWidth() - totalWidth - 2f;
                float ty = y + GUI.INSTANCE.getTextOffset();
                drawString(context, leftBracket, cx, ty, bracketColor);
                cx += Manager.FONT.width(leftBracket);
                drawString(context, numberText, cx, ty, numberColor);
                cx += Manager.FONT.width(numberText);
                drawString(context, rightBracket, cx, ty, bracketColor);
            }

            if (GUI.INSTANCE.outline.get()) {
                int outlineCol = new Color(theme.getRed(), theme.getGreen(), theme.getBlue(), (int) (theme.getAlpha() * (alpha / 255f))).getRGB();
                RenderUtil.rect(context, getX() - 1, getY(), getX(), getY() + getHeight() + 2 + animatedHeight, outlineCol);
                RenderUtil.rect(context, getX() + getWidth(), getY(), getX() + getWidth() + 1, getY() + getHeight() + 2 + animatedHeight, outlineCol);
                RenderUtil.rect(context, getX() - 1, getY() + getHeight() + 2 + animatedHeight, getX() + getWidth() + 1, getY() + getHeight() + 3 + animatedHeight, outlineCol);
            }
        }


        int scissorTop = getY() + getHeight() + 2;
        int scissorBottom = (int) Math.ceil(getY() + getHeight() + 2 + animatedHeight);
        boolean scissor = scissorBottom > scissorTop;
        if (scissor) context.enableScissor(getX(), scissorTop, getX() + getWidth(), scissorBottom);

        if (factor > 0.001f) {
            itemHeight = 0;
            for (ModuleButton b : modules) {
                if (b.isHidden()) continue;
                if (searching && !matchesSearch(b)) continue;
                b.setX(getX() + 1);
                b.setY(getY() + getHeight() + 2 + itemHeight - drawScroll);
                float bh = rowHeight(b);
                if (b.getY() + bh >= scissorTop && b.getY() <= scissorBottom) b.render(context, mouseX, mouseY, delta, alpha);
                itemHeight += bh;
            }
        }

        if (scissor) context.disableScissor();

        // Scroll bar: only when the modules do not fit, on the right edge of the list.
        if (factor > 0.001f && fullH > visibleModuleHeight + 0.5f && animatedHeight > 4) {
            float thumbH = Math.max(8, animatedHeight * visibleModuleHeight / fullH);
            float thumbY = scissorTop + (animatedHeight - thumbH) * Math.min(1f, drawScroll / (fullH - visibleModuleHeight));
            int right = getX() + getWidth();
            if (!painter.scrollBar(context, right - 2, thumbY, right, thumbY + thumbH, alpha)) {
                RenderUtil.rect(context, right - 2, thumbY, right, thumbY + thumbH,
                        new Color(theme.getRed(), theme.getGreen(), theme.getBlue(), (int) (theme.getAlpha() * (alpha / 255f))).getRGB());
            }

        }

        if (factor > 0.001f)
            for (ModuleButton b : modules)
                if (!b.isHidden()) {
                    if (searching && !matchesSearch(b)) continue;b.renderTooltip(context, mouseX, mouseY);
                }
    }

    public void mouseClicked(int mx, int my, int btn) {
        if (isHovering(mx, my)) {
            if (btn == InputConstants.MOUSE_BUTTON_LEFT) {
                x2 = x - mx;
                y2 = y - my;
                drag = true;
            }

            if (btn == InputConstants.MOUSE_BUTTON_RIGHT) {
                open = !open;
                if (!open) scrollOffset = 0;
            }
        }

        if (!open) return;
        // Rows scrolled out of the list are still laid out there: they must not take clicks.
        if (!isHoveringOverModuleList(mx, my)) return;
        boolean searching = isSearching();
        for (ModuleButton b : modules) {
            if (b.isHidden()) continue;
            if (searching && !matchesSearch(b)) continue;
            b.mouseClicked(mx, my, btn);
        }
    }

    public void mouseReleased(int mx, int my, int btn) {
        if (btn == InputConstants.MOUSE_BUTTON_LEFT) drag = false;
        for (ModuleButton b : modules) if (!b.isHidden()) b.mouseReleased(mx, my, btn);
    }

    /** Only the frame under the mouse scrolls, and only its modules: the title stays put. */
    public void mouseScrolled(double mx, double my, double amount) {
        if ((!open && !isSearching()) || !isHoveringOverModuleList(mx, my)) return;
        float fullH = contentHeight();
        float maxScroll = Math.max(0, fullH - visibleHeight(fullH, screenHeight()));
        scrollOffset -= (float) (amount * GUI.INSTANCE.scrollSpeed.getInt());
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));
    }

    public void onKeyPressed(int code) {
        if (open) for (ModuleButton b : modules) if (!b.isHidden()) b.onKeyPressed(code);
    }

    public boolean isBindingOrTyping() {
        if (!open) return false;
        for (ModuleButton b : modules) {
            if (b.isHidden() || !b.isOpen()) continue;
            for (Button btn : b.getModuleSettings()) {
                if (btn.isOpen()) return true;
            }
        }
        return false;
    }

    public void keyReleased(int code) {
        if (open) for (ModuleButton b : modules) if (!b.isHidden()) b.keyReleased(code);
    }

    public void charTyped(char c, int m) {
        if (open) for (ModuleButton b : modules) if (!b.isHidden()) b.onCharTyped(c, m);
    }

    private void drag(int mx, int my) {
        if (drag) {
            x = x2 + mx;
            y = y2 + my;
        }
    }

    private boolean isHovering(double mx, double my) {
        return mx >= x && mx <= x + getWidth() && my >= y && my <= y + getHeight();
    }

    private static float rowHeight(ModuleButton b) {
        return b.getHeight() + b.getItemHeight() + 1f + (b.isOpen() ? 1 : 0);
    }

    /** Height of every module row shown, settings included. */
    private float contentHeight() {
        float fullH = 0;
        for (ModuleButton b : modules) {
            if (b.isHidden()) continue;
            if (isSearching() && !matchesSearch(b)) continue;
            fullH += rowHeight(b);
        }
        return fullH;
    }

    /** Space kept free at the bottom of the screen: the hotbar plus a small gap above it. */
    private static final int BOTTOM_MARGIN = 30;

    /** The list stops just above the hotbar; the rest scrolls. */
    private float visibleHeight(float fullH, int screenHeight) {
        float toLimit = screenHeight - BOTTOM_MARGIN - (getY() + getHeight() + 2);
        return Math.max(0, Math.min(fullH, toLimit));
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static int screenHeight() {
        return mc().getWindow().getGuiScaledHeight();
    }

    private boolean isHoveringOverModuleList(double mx, double my) {
        float visible = visibleHeight(contentHeight(), screenHeight());
        return mx >= getX() && mx <= getX() + getWidth()
                && my >= getY() + getHeight() + 2
                && my <= getY() + getHeight() + 2 + visible;
    }

    private void drawString(GuiGraphicsExtractor ctx, String s, float x, float y, int color) {
        Manager.FONT.draw(ctx, s, x, y, color, true);
    }

    public int getWidth() {
        return GUI.INSTANCE.columnWidth();
    }

    public int getHeight() {
        return GUI.INSTANCE.rowHeight();
    }


    /** {@code c} with its alpha scaled by the GUI's fade ({@code alpha}, 0 to 255). */
    private static int scaled(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (c.getAlpha() * (alpha / 255f))).getRGB();
    }
}
