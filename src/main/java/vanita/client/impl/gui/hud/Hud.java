package vanita.client.impl.gui.hud;

import lombok.Getter;
import lombok.Setter;
import vanita.client.impl.gui.GUIScreen;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.FontModule;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.HUD;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.render.RenderUtil;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

public abstract class Hud extends Module {

    private static final ArrayList<Hud> HUD_MODULES = new ArrayList<>();

    private final NumberSetting posX = num("PosX", () -> false, 0f, 1f, 0.5f);
    private final NumberSetting posY = num("PosY", () -> false, 0f, 1f, 0.5f);
    /** When it was last dropped: an element dropped later gives way to the ones already there. */
    private final NumberSetting stackOrder = num("StackOrder", () -> false, 0f, 1000000f, 0f);

    /** Gap between two elements stacked against each other. */
    static final float STACK_GAP = 1f;

    /** How far it is moved off its spot so it does not cover an element there before it. */
    private float stackShift;
    /** Set by an element that drew nothing this frame; it then takes no room. */
    private boolean empty;
    /** It drew something last frame: other elements stack around it. */
    private boolean occupied;

    @Setter
    @Getter
    private float width;
    @Setter
    @Getter
    private float height;

    public Hud(String name, String description, float width, float height) {
        super(name, description, Category.HUD);
        this.width = width;
        this.height = height;
        HUD_MODULES.add(this);
    }

    public static ArrayList<Hud> getHudModules() {
        return HUD_MODULES;
    }

    public static void renderAll(GuiGraphicsExtractor context) {
        layout();
        for (Hud module : HUD_MODULES) {
            if (module.isEnabled()) renderModule(context, module);
        }
    }

    public static void renderModule(GuiGraphicsExtractor context, Hud module) {
        module.empty = false;
        module.render(context);
        module.occupied = !module.empty && module.width > 0 && module.height > 0;
    }

    /** Marks this frame's drawing as nothing on screen, so other elements may take its room. */
    protected void markEmpty() {
        empty = true;
    }

    /**
     * Stacks the elements so none covers another: in the order they were dropped, each one that would overlap an
     * earlier one is moved off it, up on the bottom half of the screen and down on the top half. Worked out again
     * every frame from the saved spots, so an element taken away or emptied lets the next one fall back into place.
     */
    public static void layout() {
        Hud dragged = HudEditorPage.draggedNow();
        List<Hud> order = new ArrayList<>();
        for (Hud module : HUD_MODULES) {
            module.stackShift = 0;
            if (module.isEnabled() && (module.occupied || module == dragged)) order.add(module);
        }
        // The one being dragged gives way to every other.
        order.sort(Comparator.comparing((Hud m) -> m == dragged).thenComparingDouble(m -> m.stackOrder.getFloat()));
        float[][] rects = new float[order.size()][];
        boolean[] up = new boolean[order.size()];
        for (int i = 0; i < order.size(); i++) {
            Hud m = order.get(i);
            rects[i] = new float[]{m.getX(), m.naturalY(), m.width, m.height};
            up[i] = m.getPosY() > 0.5f;
        }
        float[] shifts = stackShifts(rects, up, STACK_GAP);
        for (int i = 0; i < order.size(); i++) order.get(i).stackShift = shifts[i];
    }

    /**
     * How far each rect {x, y, w, h} must move up (when {@code up}) or down so it overlaps none before it, the
     * earlier ones already moved; {@code gap} apart.
     */
    static float[] stackShifts(float[][] rects, boolean[] up, float gap) {
        int n = rects.length;
        float[] ys = new float[n];
        float[] shifts = new float[n];
        for (int i = 0; i < n; i++) {
            float x = rects[i][0], w = rects[i][2], h = rects[i][3];
            float y = rects[i][1];
            // Each move goes the same way, so it settles within one pass per earlier rect.
            for (int pass = 0; pass <= i; pass++) {
                boolean moved = false;
                for (int j = 0; j < i; j++) {
                    float bx = rects[j][0], bw = rects[j][2], bh = rects[j][3], by = ys[j];
                    boolean overlaps = x < bx + bw && bx < x + w && y < by + bh + gap && by < y + h + gap;
                    if (!overlaps) continue;
                    y = up[i] ? by - gap - h : by + bh + gap;
                    moved = true;
                }
                if (!moved) break;
            }
            ys[i] = y;
            shifts[i] = y - rects[i][1];
        }
        return shifts;
    }

    /** Dropped after every other element: it is the one that gives way. */
    void droppedLast() {
        float last = 0;
        for (Hud module : HUD_MODULES) {
            if (module != this) last = Math.max(last, module.stackOrder.getFloat());
        }
        stackOrder.set(last + 1);
    }

    /** How far it is moved off its saved spot by the stacking. */
    float stackShift() {
        return stackShift;
    }

    public void render(GuiGraphicsExtractor context) {}

    public float getPosX() { return posX.getFloat(); }

    public float getPosY() { return posY.getFloat(); }

    public void setPosX(float v) { posX.set(v); }

    public void setPosY(float v) { posY.set(v); }

    public int getOffset() {
        return HUD.getInstance() != null ? HUD.getInstance().offset.getInt() : 2;
    }

    public float getX() {
        int offset = getOffset();
        return offset + getPosX() * (MC.getWindow().getGuiScaledWidth() - width - 2 * offset);
    }

    /** Its saved spot down the screen, before stacking or the chat and ClickGUI moving it. */
    float naturalY() {
        int offset = getOffset();
        return offset + getPosY() * (MC.getWindow().getGuiScaledHeight() - height - 2 * offset);
    }

    public float getY() {
        float baseY = naturalY() + stackShift;
        if (MC.gui.screen() instanceof ChatScreen) {
            float heightWithChat = MC.getWindow().getGuiScaledHeight() - 14;
            baseY = Math.min(baseY + getHeight(), heightWithChat) - getHeight();
        }
        if (MC.gui.screen() instanceof GUIScreen gui) {
            // The ClickGUI's tab bar would cover an element at the top: it goes just below the bar meanwhile.
            float below = GUIScreen.barBottom() + 2;
            float left = drawnX();
            if (baseY < below && gui.tabsCover(left, left + getWidth(), MC.getWindow().getGuiScaledWidth())) baseY = below;
        }
        return baseY;
    }

    /** Where the element is drawn across: {@link #getX} unless it places itself otherwise. */
    protected float drawnX() {
        return getX();
    }

    public void renderEditor(GuiGraphicsExtractor context) {
        if (MC.player == null || MC.level == null) return;
        HudEditorPage editor = HudEditorPage.getInstance();
        float x = getX();
        float y = getY();
        boolean shouldDrawDescription = isHovering() && !editor.anyHover;
        if (editor.currentDragging != null) {
            shouldDrawDescription = editor.currentDragging == this;
        }
        if (shouldDrawDescription) {
            int textWidth = textWidth(getName());
            int textHeight = textHeight();
            float textX = x + width + 5;
            if (textX + textWidth > MC.getWindow().getGuiScaledWidth()) {
                textX = x - 5 - textWidth;
            }
            drawText(context, getName(), textX, y + height / 2f - textHeight / 2f, -1);
            editor.anyHover = true;
        }
        if (editor.currentDragging == this) {
            RenderUtil.rect(context, x - 2, y - 2, x + width + 1, y + height + 1, new Color(255, 255, 255, 80).getRGB());
        }
        Color theme = GUI.INSTANCE.theme.get();
        int outlineCol = new Color(theme.getRed(), theme.getGreen(), theme.getBlue(), (int) (theme.getAlpha() * 0.8f)).getRGB();
        RenderUtil.drawRectOutline(context, (int) (x - 1), (int) (y - 1), (int) (x + width + 1), (int) (y + height + 1), outlineCol);
    }

    public void setBounds(float x, float y, float width, float height) {
        this.width = width;
        this.height = height;
        setPosX(x / MC.getWindow().getGuiScaledWidth());
        setPosY(y / MC.getWindow().getGuiScaledHeight());
    }

    protected void drawText(GuiGraphicsExtractor context, String text, float x, float y, int color) {
        FontModule font = FontModule.INSTANCE;
        if (font != null && font.isEnabled() && font.glow.get()) {
            int rgb = (font.glowCustom.get() ? font.glowColor.getRGB() : color) & 0xFFFFFF;
            int alpha = Math.round((color >>> 24) * font.glowStrength.getFloat() / 100f);
            Manager.FONT.drawGlow(context, text, x, y, alpha << 24 | rgb, font.glowRadius.getFloat());
        }
        Manager.FONT.draw(context, text, x, y, color, true);
    }

    protected int textWidth(String text) {
        return Manager.FONT.width(text);
    }

    protected int segmentedTextWidth(String... segments) {
        return sumSegmentWidths(this::textWidth, segments);
    }

    static int sumSegmentWidths(ToIntFunction<String> width, String... segments) {
        int total = 0;
        for (String segment : segments) {
            if (segment != null && !segment.isEmpty()) total += width.applyAsInt(segment);
        }
        return total;
    }

    protected static int alignedTextOffset(int containerWidth, int lineWidth, float position) {
        if (position > 0.5f) return containerWidth - lineWidth;
        if (position == 0.5f) return containerWidth / 2 - lineWidth / 2;
        return 0;
    }

    protected static float centeredTextX(int containerWidth, int textWidth) {
        return (containerWidth - textWidth) / 2.0f;
    }

    protected int textHeight() {
        return Manager.FONT.height();
    }

    public int getMouseX() {
        return (int) (MC.mouseHandler.xpos() / MC.getWindow().getGuiScale());
    }

    public int getMouseY() {
        return (int) (MC.mouseHandler.ypos() / MC.getWindow().getGuiScale());
    }

    public boolean isHovering() {
        return isHovering(getMouseX(), getMouseY());
    }

    public boolean isHovering(int mouseX, int mouseY) {
        float x = getX();
        float y = getY();
        return mouseX >= x - 1 && mouseX <= x + width + 1 && mouseY >= y - 1 && mouseY <= y + height + 1;
    }
}
