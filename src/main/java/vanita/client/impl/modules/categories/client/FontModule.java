package vanita.client.impl.modules.categories.client;

import com.google.auto.service.AutoService;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.StringSetting;
import vanita.client.impl.util.font.FontConfig;
import vanita.client.impl.util.font.FontStyle;
import vanita.client.impl.util.font.ShadowMode;

import java.awt.Color;

@AutoService(Module.class)
public final class FontModule extends Module {
    public static FontModule INSTANCE;

    public final StringSetting name = str("Name", "Font family", "Verdana");
    public final NumberSetting size = num("Size", "Font size", 8, 48, 18);
    public final EnumSetting<FontStyle> style = enm("Style", "Font style", FontStyle.Plain);
    public final BooleanSetting antiAlias = bool("AntiAlias", "Smooth anti-aliased font rendering", true);
    public final NumberSetting xOffset = num("X Offset", "Horizontal text offset", -10, 10, 0);
    public final NumberSetting yOffset = num("Y Offset", "Vertical text offset", -10, 10, 0);
    public final NumberSetting widthOffset = num("Width Offset", "Text width offset", -10, 10, 0);
    public final NumberSetting heightOffset = num("Height Offset", "Text height offset", -10, 10, 0);
    public final EnumSetting<ShadowMode> shadow = enm("Shadow", "Text shadow mode", ShadowMode.Default);
    public final NumberSetting shadowOffset = num("Shadow Offset", () -> shadow.get() == ShadowMode.Custom,
            -2.0f, 2.0f, 0.5f, 0.1f);
    public final BooleanSetting glow = bool("Glow", "A soft glow around HUD text; needs the custom font", false);
    public final NumberSetting glowRadius = num("Radius", "How far the glow spreads", 0.5, 6.0, 2.0, 0.5).withSuffix("px").in(glow);
    public final NumberSetting glowStrength = num("Strength", "How bright the glow is", 1, 100, 60, 1, null, null).withSuffix("%").in(glow);
    public final BooleanSetting glowCustom = bool("CustomColor", "One colour for every glow instead of each text's own", false).in(glow);
    public final ColorSetting glowColor = color("Color", "Colour of the glow", glowCustom::get, new Color(70, 130, 255), false).in(glow);

    public FontModule() {
        super("Font", "Configures text rendered by Vanita.", Category.CLIENT);
        INSTANCE = this;
        setHidden(false);
    }

    @Override
    public void onEnable() {
        syncFont();
    }

    @Override
    public void onDisable() {
        syncFont();
    }

    @Override
    public void onTick() {
        syncFont();
    }

    private void syncFont() {
        if (Manager.FONT != null) Manager.FONT.sync(this);
    }

    public FontConfig snapshot(int guiScale) {
        return new FontConfig(
                name.get(),
                size.getInt(),
                style.get(),
                antiAlias.get(),
                xOffset.getInt(),
                yOffset.getInt(),
                widthOffset.getInt(),
                heightOffset.getInt(),
                shadow.get(),
                shadowOffset.getFloat(),
                guiScale
        );
    }
}
