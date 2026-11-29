package vanita.client.impl.gui.settings;

import lombok.Getter;
import lombok.Setter;
import vanita.client.impl.gui.GUIScreen;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.setting.settings.BindSetting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ChoiceSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.setting.settings.ActionSetting;
import vanita.client.impl.setting.settings.SoundSetting;
import vanita.client.impl.modules.categories.client.Sounds;
import vanita.client.impl.setting.settings.SetSetting;
import vanita.client.impl.setting.settings.StringSetting;
import vanita.client.impl.theme.ClientThemeStore;
import vanita.client.impl.util.animation.Anim;
import vanita.client.impl.util.render.RenderUtil;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.management.Manager;
import vanita.client.impl.util.keyboard.KeyCodes;
import vanita.client.impl.util.keyboard.Keybinding;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Locale;

public class ModuleButton extends Button {

    private final ArrayList<Button> settings = new ArrayList<>();
    @Getter
    private final Module module;
    @Getter
    private float itemHeight;
    @Setter
    @Getter
    private boolean hidden;

    /** Hover sound: the cursor was on this row last frame. */
    private boolean hovered;
    private final Anim enableAnim = new Anim(0f);

    private final Anim descAnim = new Anim(0f);

    public ModuleButton(Module module) {
        super(module.getName());
        this.module = module;
        for (Setting<?> set : module.getSettings()) {
            if (set instanceof BooleanSetting bs) settings.add(new BooleanButton(bs, this));
            else if (set instanceof GroupSetting gs) settings.add(new GroupButton(gs, this));
            else if (set instanceof StringSetting ss) settings.add(new StringButton(ss, this));
            else if (set instanceof NumberSetting ns) settings.add(new SliderButton(ns, this));
            else if (set instanceof ColorSetting cs) settings.add(new ColorButton(cs, this));
            else if (set instanceof BindSetting bd) settings.add(new BindButton(bd, this));
            else if (set instanceof EnumSetting<?> es) settings.add(new EnumButton(es, this));
            else if (set instanceof SoundSetting so) settings.add(new SoundButton(so, this));
            else if (set instanceof RegistryListSetting rl) settings.add(new RegistryListButton(rl, this));
            else if (set instanceof SetSetting<?> st) settings.add(new ArrayButton(st, this));
            else if (set instanceof ChoiceSetting ch) settings.add(new ChoiceButton(ch, this));
            else if (set instanceof ActionSetting ac) settings.add(new ActionButton(ac, this));
        }
    }

    public ArrayList<Button> getModuleSettings() {
        return settings;
    }

    @Override
    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float t, int alpha) {
        boolean hoveredNow = isHovering(mouseX, mouseY);
        if (hoveredNow && !hovered) {
            Sounds.trigger(Sounds.Event.HOVER);
        }
        hovered = hoveredNow;
        Color theme = GUI.INSTANCE.theme.get();

        float hover = hoverAnim.to(hoveredNow ? 1f : 0f, 25f);
        float enabled = enableAnim.to(module.isEnabled() ? 1f : 0f, 20f);

        int textCol;
        String prefix;
        if (!ClientThemeStore.active().painter().moduleRow(context, getX(), getY(), getX() + getWidth(), getY() + getHeight(), enabled, hover, alpha)) {
            if (GUI.INSTANCE.darkBackground.get()) {
                RenderUtil.rect(context, getX(), getY(), getX() + getWidth(), getY() + getHeight(),
                        new Color(0, 0, 0, (int) (60 * (alpha / 255f))).getRGB());
            }
            Color off = GUI.INSTANCE.disabledModule.get();
            if (enabled < 0.999f && off.getAlpha() > 0) {
                RenderUtil.rect(context, getX(), getY(), getX() + getWidth(), getY() + getHeight(),
                        new Color(off.getRed(), off.getGreen(), off.getBlue(), (int) (off.getAlpha() * (1f - enabled) * (alpha / 255f))).getRGB());
            }
            if (enabled > 0.001f) {
                Color on = GUI.INSTANCE.enabledModule.get();
                GUI.accent(context, getX(), getY(), getX() + getWidth(), getY() + getHeight(), on,
                        (int) (on.getAlpha() * enabled * (alpha / 255f)));
            }
            if (hover > 0.001f) {
                RenderUtil.rect(context, getX(), getY(), getX() + getWidth(), getY() + getHeight(),
                        new Color(255, 255, 255, (int) (50 * hover * (alpha / 255f))).getRGB());
            }
        }
        if (GUI.INSTANCE.text.get() == GUI.Text.Custom) {
            Color c = module.isEnabled() ? GUI.INSTANCE.enabledText.get() : GUI.INSTANCE.disabledText.get();
            textCol = new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (c.getAlpha() * (alpha / 255f))).getRGB();
        } else {
            textCol = new Color(255, 255, 255, alpha).getRGB();
        }
        prefix = (GUI.INSTANCE.text.get() == GUI.Text.Separate && !module.isEnabled()) ? "\u00a77" : "";


        // The name stops short of the gear and the bind; too long, it scrolls while hovered.
        boolean bind = GUI.INSTANCE.binds.get() && !module.bind.get().isNone();
        float nameRoom = textRight() - textLeft()
                - (GUI.INSTANCE.gear.get() ? width(GEAR) + 2 : 0)
                - (bind ? width("[" + bindLabel(module.bind.get()) + "]") * BIND_SCALE + 2 : 0);
        drawLabel(context, prefix + module.getName(), textLeft(), getY(), nameRoom, textCol, alpha, hoveredNow);
        shownNameWidth = Math.min(width(module.getName()), nameRoom);

        if (GUI.INSTANCE.gear.get()) {
            // Closed "...", open the dots fill up again and again: . .. ...
            String sym = isOpen() ? GEAR.substring(0, (int) (System.currentTimeMillis() / GEAR_STEP_MS % GEAR.length()) + 1) : GEAR;
            int gearCol = new Color(255, 255, 255, alpha).getRGB();
            drawString(context, sym, textRight() - width(GEAR), getY(), gearCol, alpha);
        }

        if (GUI.INSTANCE.binds.get() && !module.bind.get().isNone()) renderBind(context, alpha);

        float targetItem = 0f;
        if (isOpen()) {
            targetItem = 1f;
            for (Button btn : settings) {
                if (!btn.getSetting().isVisible()) continue;
                targetItem += btn.getTotal() + 1;
            }
        }
        itemHeight = openAnim.to(targetItem, 25f);

        if (itemHeight > 0.5f) {
            int clipBottom = (int) Math.ceil(getY() + getHeight() + itemHeight) + 2;
            context.enableScissor((int) (getX() - 1), (int) (getY() + getHeight()), (int) (getX() + getWidth() + 1), clipBottom);
            float yo = 1;
            for (Button btn : settings) {
                if (!btn.getSetting().isVisible()) continue;
                btn.setX(getX() + 2);
                btn.setY(getY() + getHeight() + yo);
                btn.setWidth(getWidth() - 4);
                btn.setHeight(getHeight() - 1);
                btn.render(context, mouseX, mouseY, t, alpha);
                // Only the part of the row inside the opening clip counts.
                if (btn.entered(mouseY < clipBottom && btn.isHovering(mouseX, mouseY))) Sounds.trigger(Sounds.Event.HOVER);
                yo += btn.getTotal() + 1;
            }
            if (enabled > 0.001f && !ClientThemeStore.active().painter().settingsFrame(context, getX(), getY() + getHeight(),
                    getX() + getWidth(), getY() + getHeight() + itemHeight + 1, enabled, alpha)) {
                int borderCol = new Color(theme.getRed(), theme.getGreen(), theme.getBlue(),
                        (int) (theme.getAlpha() * enabled * (alpha / 255f))).getRGB();
                RenderUtil.rect(context, getX(), getY() + getHeight(), getX() + 1, getY() + getHeight() + itemHeight, borderCol);
                RenderUtil.rect(context, getX() + getWidth() - 1, getY() + getHeight(), getX() + getWidth(), getY() + getHeight() + itemHeight, borderCol);
                RenderUtil.rect(context, getX(), getY() + getHeight() + itemHeight, getX() + getWidth(), getY() + getHeight() + itemHeight + 1, borderCol);
            }
            context.disableScissor();
        }
    }

    private static final float BIND_SCALE = 0.7f;
    /** How wide the name was drawn this frame: the bind follows it. */
    private float shownNameWidth;
    private static final String GEAR = "...";
    private static final long GEAR_STEP_MS = 300;

    /** Binds: the module's key, small, right after its name, like [V] or [MOUSE3]. */
    private void renderBind(GuiGraphicsExtractor context, int alpha) {
        String bind = "[" + bindLabel(module.bind.get()) + "]";
        float x = textLeft() + shownNameWidth + 1;
        float y = getY() + getTextOffset() + 1;
        int color = new Color(170, 170, 170, alpha).getRGB();
        context.pose().pushMatrix();
        context.pose().translate(x, y);
        context.pose().scale(BIND_SCALE, BIND_SCALE);
        Manager.FONT.draw(context, bind, 0, 0, color, true);
        context.pose().popMatrix();
    }

    static String bindLabel(Keybinding bind) {
        if (bind.isMouse()) return "MOUSE" + (bind.mouseButton() + 1);
        // The bind is a GLFW code; the game names the SDL key (the layout's character for printable keys).
        int sdl = KeyCodes.toSdl(bind.code());
        if (sdl < 0) return bind.displayName();
        return InputConstants.Type.KEYBOARD.getOrCreate(sdl).getDisplayName().getString().toUpperCase(Locale.ROOT);
    }

    public void renderTooltip(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        GUI.DescriptionMode mode = GUI.INSTANCE.showDescription.get();
        boolean show = !hidden
                && !module.getDescription().isEmpty()
                && mode != GUI.DescriptionMode.Off
                && isHovering(mouseX, mouseY);
        float d = descAnim.to(show ? 1f : 0f, 20f);
        if (d <= 0.001f) return;
        int a = (int) (255 * d);
        if (mode == GUI.DescriptionMode.Center) renderDescriptionCenter(context, a);
    }

    private void renderDescriptionCenter(GuiGraphicsExtractor ctx, int a) {
        int screenW = mc.getWindow().getGuiScaledWidth();
        int textW = width(module.getDescription());
        int x = (screenW - textW) / 2;
        // Under the tab bar, past the search bar's slot and the HUD text pushed below the bar.
        int below = GUIScreen.barBottom() + 3 + GUI.INSTANCE.rowHeight() + 3;
        drawString(ctx, module.getDescription(), x, below, new Color(255, 255, 255, a).getRGB(), a);
    }

    @Override
    public void mouseClicked(int mx, int my, int btn) {
        if (isHovering(mx, my)) {
            if (btn == InputConstants.MOUSE_BUTTON_LEFT) {
                module.toggle();
                Sounds.trigger(module.isEnabled() ? Sounds.Event.ENABLE : Sounds.Event.DISABLE);
            } else if (btn == InputConstants.MOUSE_BUTTON_RIGHT) {
                setOpen(!isOpen());
                Sounds.trigger(Sounds.Event.EXPAND);
            }
        }
        if (!isOpen()) return;
        // Snapshot first: opening a group mid-loop would hand this same click to children
        // that are not laid out yet.
        ArrayList<Button> visible = new ArrayList<>();
        for (Button b : settings) if (b.getSetting().isVisible()) visible.add(b);
        for (Button b : visible) b.mouseClicked(mx, my, btn);
    }

    @Override
    public void mouseReleased(int mx, int my, int btn) {
        if (isOpen()) for (Button b : settings) if (b.getSetting().isVisible()) b.mouseReleased(mx, my, btn);
    }

    @Override
    public void onKeyPressed(int code) {
        if (isOpen()) for (Button b : settings) if (b.getSetting().isVisible()) b.onKeyPressed(code);
    }

    @Override
    public void keyReleased(int code) {
        if (isOpen()) for (Button b : settings) if (b.getSetting().isVisible()) b.keyReleased(code);
    }

    @Override
    public void onCharTyped(char c, int m) {
        if (isOpen()) for (Button b : settings) if (b.getSetting().isVisible()) b.onCharTyped(c, m);
    }

    @Override
    public int getWidth() {
        return GUI.INSTANCE.columnWidth() - 2;
    }

    @Override
    public int getHeight() {
        return GUI.INSTANCE.rowHeight();
    }

    public static int moduleRowHeight(int guiHeight, int fontHeight, int textOffset) {
        return rowHeight(12 + guiHeight, fontHeight, textOffset);
    }
}
