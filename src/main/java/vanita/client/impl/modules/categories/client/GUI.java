package vanita.client.impl.modules.categories.client;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import vanita.client.impl.gui.GUIScreen;
import vanita.client.impl.gui.LiquidMetal;
import vanita.client.impl.util.render.RenderUtil;
import vanita.client.impl.gui.settings.Button;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.StringSetting;
import vanita.client.impl.management.managers.CommandManager;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.chat.ChatUtil;
import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.util.keyboard.KeyCodes;

import java.awt.Color;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class GUI extends Module {
    public static GUI INSTANCE;

    // Grouped so the list reads by topic; saved configs still find each setting by its name.
    public final GroupSetting backgroundGroup = group("Background");
    public ColorSetting backgroundGradient = color("Background Gradient", "Gradient drawn behind the columns", new Color(0, 0, 0, 90), true).shade(Shade.DEEP).in(backgroundGroup);
    public BooleanSetting blur = bool("Blur", "Blur background", false).in(backgroundGroup);
    public BooleanSetting darken = bool("Darken", "Darken background", true).in(backgroundGroup);
    public NumberSetting darkenStrength = num("Darken Strength", () -> this.darken.get(), 0, 255, 120).in(backgroundGroup);

    public final GroupSetting colorsGroup = group("Colors");
    public ColorSetting categoryBackground = color("Category Background", "Background behind each category's modules", new Color(0, 0, 0, 100), true).shade(Shade.DEEP).in(colorsGroup);
    public ColorSetting disabledModule = color("Disabled Module", "Fill of a module that is off", new Color(0, 0, 0, 0), true).shade(Shade.DEEP).in(colorsGroup);
    public ColorSetting disabledText = color("Disabled Text", () -> this.text.get() == Text.Custom, Color.GRAY, true).shade(Shade.MUTED).in(colorsGroup);
    public ColorSetting enabledModule = color("Enabled Module", "Fill of a module that is on (Sync follows Theme)", new Color(163, 135, 255, 255), true).in(colorsGroup);
    public ColorSetting enabledText = color("Enabled Text", () -> this.text.get() == Text.Custom, Color.WHITE, true).shade(Shade.PALE).in(colorsGroup);
    public EnumSetting<Fill> fill = enm("Fill", "Flat: the accent colour. Liquid: an animated metal made of it", Fill.Liquid).in(colorsGroup);
    public NumberSetting flow = num("Flow", () -> this.fill.get() == Fill.Liquid, 0.1, 4, 1.0, 0.1).in(colorsGroup);
    public EnumSetting<Text> text = enm("Text", "Module text style", Text.Separate).in(colorsGroup);
    public ColorSetting theme = color("Theme", "GUI accent color", new Color(163, 135, 255, 255), true).in(colorsGroup);

    public final GroupSetting commandsGroup = group("Commands");
    /** The command prefix; a value CommandManager.prefixProblem refuses is dropped and the old one kept. */
    public StringSetting prefix = register(new StringSetting("Prefix", "Starts client commands: one character, not a letter (.prefix <char>)", ".") {
        @Override
        protected String sanitize(String value) {
            String problem = CommandManager.prefixProblem(value);
            if (problem == null) return value;
            if (get() != null) ChatUtil.sendError(problem);
            return get() != null ? get() : ".";
        }
    }).in(commandsGroup);

    public final GroupSetting layoutGroup = group("Layout");
    public BooleanSetting farmModules = bool("FarmModules", "Moves the farming modules to their own Farm column", false).in(layoutGroup);
    public NumberSetting height = num("Height", "Extra module height", -2, 4, 0).in(layoutGroup);
    public BooleanSetting recenter = bool("Recenter", "Recenter all frames to middle of screen", false).in(layoutGroup);
    public NumberSetting scrollSpeed = num("Scroll Speed", "Pixels per scroll step", 1, 50, 10).in(layoutGroup);
    public NumberSetting width = num("Width", "Extra module width", -50, 150, 0).in(layoutGroup);

    public final GroupSetting modulesGroup = group("Modules");
    public BooleanSetting binds = bool("Binds", "Shows each module's bind next to its name", false).in(modulesGroup);
    public BooleanSetting darkBackground = bool("Dark Background", "Darken module background", false).in(modulesGroup);
    public EnumSetting<DescriptionMode> showDescription = enm("Description", "Description mode", DescriptionMode.Center).in(modulesGroup);
    public BooleanSetting gear = bool("Gear", "Shows ... on each module, animated while its settings are open", true).in(modulesGroup);
    public BooleanSetting outline = bool("Outline", "Outline frames", true).in(modulesGroup);
    public BooleanSetting showCount = bool("Show Count", "Show module count", true).in(modulesGroup);


    public GUI() {
        super("GUI", "Opens the click gui", Category.CLIENT);
        INSTANCE = this;
        enabledModule.setSync(true);
        setBind(KeyCodes.toGlfw(InputConstants.KEY_RSHIFT));
    }

    @Override
    public boolean restoresEnabled() {
        return false;
    }

    @Override
    public void onEnable() {
        GUIScreen screen = GUIScreen.getInstance();
        screen.openOver(MC.gui.screen());
        MC.gui.setScreen(screen);
        Sounds.trigger(Sounds.Event.GUI_OPEN);
    }

    public int getTextOffset() {
        int h = height.getInt();
        if (h == -2) return 1;
        if (h == 2) return 3;
        return 2;
    }

    /** Height of a module row and of a column's title. */
    public int rowHeight() {
        int configured = 12 + height.getInt();
        return Button.rowHeight(configured, Manager.FONT.height(), getTextOffset());
    }

    public int columnWidth() {
        return 100 + width.getInt();
    }

    public enum Fill {
        Flat, Liquid
    }

    /**
     * Fills the rectangle with the accent colour, at {@code alpha} (0 to 255): as it is, or as the liquid metal made
     * of it. The flat colour is also what shows when the metal cannot be drawn.
     */
    public static void accent(GuiGraphicsExtractor g, float x, float y, float x2, float y2, int alpha) {
        accent(g, x, y, x2, y2, INSTANCE.theme.get(), alpha);
    }

    /** {@link #accent} with the colour {@code c} in place of Theme: flat, or the liquid metal made of it. */
    public static void accent(GuiGraphicsExtractor g, float x, float y, float x2, float y2, Color c, int alpha) {
        alpha = Math.max(0, Math.min(255, alpha));
        if (alpha == 0) return;
        if (INSTANCE.fill.get() == Fill.Liquid
                && LiquidMetal.rect(g, x, y, x2, y2, c.getRGB(), alpha, INSTANCE.flow.getFloat())) return;
        RenderUtil.rect(g, x, y, x2, y2, new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha).getRGB());
    }

    public enum Text {
        Normal, Separate, Custom
    }

    public enum DescriptionMode {
        Off, Center
    }
}