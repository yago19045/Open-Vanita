package vanita.client.impl.gui.settings;

import lombok.Getter;
import lombok.Setter;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.theme.ClientThemeStore;
import vanita.client.impl.util.animation.Anim;
import vanita.client.impl.util.render.Marquee;
import vanita.client.impl.util.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.awt.Color;

public class Button {

    @Setter
    @Getter
    private String name;
    @Getter
    private final Setting setting;
    @Getter
    private final ModuleButton button;
    @Setter
    @Getter
    private float x;
    @Setter
    @Getter
    private float y;
    @Setter
    @Getter
    private int width;
    @Setter
    @Getter
    private int height;
    @Setter
    @Getter
    private int total;
    @Setter
    @Getter
    private boolean open;

    protected final Anim hoverAnim = new Anim(0f);
    protected final Anim openAnim = new Anim(0f);

    protected final Minecraft mc = Minecraft.getInstance();

    /** Hover sound: the cursor was on this row last frame. */
    private boolean hoveredLast;

    public Button(Setting setting, ModuleButton button) {
        this.setting = setting;
        this.button = button;
        this.name = setting.getName();
    }

    public Button(String name) {
        this.setting = null;
        this.button = null;
        this.name = name;
    }

    public void render(GuiGraphicsExtractor context, int mx, int my, float t, int alpha) {
        if (button != null && !button.isOpen() && open) open = false;
    }

    public void mouseClicked(int mx, int my, int btn) {
    }

    public void mouseReleased(int mx, int my, int btn) {
    }

    public void onKeyPressed(int code) {
    }

    public void keyReleased(int code) {
    }

    public void onCharTyped(char c, int m) {
    }

    /** True on the frame the cursor enters this row. */
    public boolean entered(boolean hoveredNow) {
        boolean entered = hoveredNow && !hoveredLast;
        hoveredLast = hoveredNow;
        return entered;
    }

    public boolean isHovering(double mx, double my) {
        return mx >= getX() && mx <= getX() + getWidth() && my >= getY() && my <= getY() + getHeight();
    }

    protected boolean isHovering(double mx, double my, float x1, float y1, float x2, float y2) {
        return mx >= x1 && mx <= x2 && my >= y1 && my <= y2;
    }

    /** The row's hover, animated; every row keeps one, drawn or not. */
    protected float hover(int mx, int my) {
        return hoverAnim.to(isHovering(mx, my) ? 1f : 0f, 25f);
    }

    protected void renderHover(GuiGraphicsExtractor ctx, int mx, int my, int alpha) {
        float hover = hover(mx, my);
        if (hover <= 0.001f) return;
        if (ClientThemeStore.active().painter().hover(ctx, getX(), getY(), getX() + getWidth(), getY() + getHeight(), hover, alpha)) return;
        RenderUtil.rect(ctx, getX(), getY(), getX() + getWidth(), getY() + getHeight(),
                new Color(255, 255, 255, (int) (50 * hover * (alpha / 255f))).getRGB());
    }

    /** Where a row's text starts. */
    protected float textLeft() {
        return getX() + 2;
    }

    /** Where right-aligned text ends; see textLeft. */
    protected float textRight() {
        return getX() + getWidth() - 2;
    }

    protected void drawString(GuiGraphicsExtractor ctx, String s, float x, float y, int color, int alpha) {
        Color c = new Color(color);
        int col = new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha).getRGB();
        Manager.FONT.draw(ctx, s, x, y + getTextOffset(), col, true);
    }

    /**
     * A label from {@code x} to {@code x + room}: too long, it is cut with "..." and, while the cursor is on the row,
     * scrolls like a marquee to show the rest.
     */
    protected void drawLabel(GuiGraphicsExtractor ctx, String s, float x, float y, float room, int color, int alpha, boolean hovered) {
        Marquee.draw(ctx, s, x, y + getTextOffset(), room, hovered, (text, dx) -> drawString(ctx, text, dx, y, color, alpha));
    }

    protected int width(String s) {
        return Manager.FONT.width(s);
    }

    protected int lineHeight() {
        return Manager.FONT.height();
    }

    public static int rowHeight(int configuredHeight, int fontHeight, int textOffset) {
        return Math.max(configuredHeight, fontHeight + textOffset);
    }

    public int getTextOffset() {
        return GUI.INSTANCE.getTextOffset();
    }

}
