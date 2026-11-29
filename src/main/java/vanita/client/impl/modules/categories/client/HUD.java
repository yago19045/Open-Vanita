package vanita.client.impl.modules.categories.client;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.effect.MobEffectInstance;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.render.HudFade;
import vanita.client.impl.util.render.HudFade.Mode;

import java.awt.Color;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class HUD extends Module {
    private static HUD INSTANCE;

    public final BooleanSetting glassBlur = bool("GlassBlur", "Blurs the world behind the HUD capsules of the Liquid Glass theme", true);
    public NumberSetting offset = num("Offset", 0, 5, 2);
    public final EnumSetting<Icons> icons = enm("Icons", "Vanilla's potion icons: hidden, left where they are, or moved below the HUD elements over them", Icons.Keep);
    public final GroupSetting colors = group("Colors");
    public final EnumSetting<Mode> fade = enm("Fade", "Colour animation for HUD text", Mode.None).in(colors);
    public final NumberSetting fadeOffset = num("FadeOffset", "Colour offset between rows or characters", () -> fade.get() != Mode.None, 0, 100, 19, 1, null, null).in(colors);
    public final NumberSetting colorAmount = num("ColorAmount", "Number of colours in the Raw palette", () -> fade.get() == Mode.Raw, 2, 4, 4, 1, null, null).in(colors);
    public final NumberSetting fadeSpeed = num("FadeSpeed", "Animation speed; zero freezes the colours", () -> fade.get() != Mode.None, 0, 100, 29, 1, null, null).in(colors);
    public final BooleanSetting mixColors = bool("MixColors", "Blend between Raw palette colours", () -> fade.get() == Mode.Raw, true).in(colors);
    public final ColorSetting textColor = color("Color", "Fixed colour and first Pulse colour", () -> fade.get() != Mode.Raw && fade.get() != Mode.Rainbow, new Color(163, 135, 255), false).in(colors);
    public final ColorSetting secondColor = color("SecondColor", "Second Pulse colour", () -> fade.get() == Mode.Pulse, new Color(255, 0, 128), false).shade(Shade.LIGHTER).in(colors);
    public final ColorSetting color1 = color("Color1", "First Raw colour", () -> fade.get() == Mode.Raw, new Color(128, 0, 255), false).in(colors);
    public final ColorSetting color2 = color("Color2", "Second Raw colour", () -> fade.get() == Mode.Raw, Color.WHITE, false).shade(Shade.PALE).in(colors);
    public final ColorSetting color3 = color("Color3", "Third Raw colour", () -> fade.get() == Mode.Raw && colorAmount.getInt() >= 3, new Color(128, 0, 255), false).shade(Shade.DARKER).in(colors);
    public final ColorSetting color4 = color("Color4", "Fourth Raw colour", () -> fade.get() == Mode.Raw && colorAmount.getInt() >= 4, Color.WHITE, false).shade(Shade.LIGHTER).in(colors);

    public enum Icons { Hide, Keep, Move }

    /** Vanilla's icon slot: 24 px icons every 25 px, beneficial at y 1, the rest a row lower at y 27. */
    private static final int ICON_STEP = 25;
    private static final int ROW_HEIGHT = 26;
    private static final int GAP = 2;

    public HUD() {
        super("HUD", "Settings for the HUD elements; they are placed in the HudEditor tab", Category.CLIENT);
        INSTANCE = this;
    }

    public static HUD getInstance() {
        return INSTANCE;
    }

    @Override
    public boolean restoresEnabled() {
        return false;
    }

    /** Only settings: the editor itself is the ClickGUI's HudEditor tab, so turning this on does nothing. */
    @Override
    public void onEnable() {
        disable();
    }

    public static boolean hidesIcons() {
        return INSTANCE != null && INSTANCE.icons.get() == Icons.Hide;
    }

    /** How far down Move puts the potion icons: below every enabled element over them, 0 with none there. */
    public static float iconShift(GuiGraphicsExtractor graphics) {
        if (INSTANCE == null || INSTANCE.icons.get() != Icons.Move || MC.player == null) return 0;
        int good = 0, bad = 0;
        for (MobEffectInstance effect : MC.player.getActiveEffects()) {
            if (!effect.showIcon()) continue;
            if (effect.getEffect().value().isBeneficial()) good++;
            else bad++;
        }
        if (good + bad == 0) return 0;
        float left = graphics.guiWidth() - ICON_STEP * Math.max(good, bad);
        float height = bad > 0 ? 2 * ROW_HEIGHT : ROW_HEIGHT;
        float shift = 0;
        // Each move can bring the icons over another element: settle once nothing overlaps.
        for (boolean moved = true; moved; ) {
            moved = false;
            for (Hud hud : Hud.getHudModules()) {
                if (!hud.isEnabled() || hud.getX() + hud.getWidth() <= left) continue;
                float top = hud.getY(), bottom = top + hud.getHeight();
                if (bottom > shift && top < shift + height) {
                    shift = bottom + GAP;
                    moved = true;
                }
            }
        }
        return shift;
    }

    public Color getColor(int i) {
        return HudFade.color(fade.get(), System.currentTimeMillis(), i, fadeOffset.getDouble(), fadeSpeed.getDouble(),
                mixColors.get(), colorAmount.getInt(), fade.get() == Mode.Raw ? color1.get() : textColor.get(),
                fade.get() == Mode.Raw ? color2.get() : secondColor.get(), color3.get(), color4.get());
    }
}
