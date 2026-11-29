package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import org.joml.Vector3f;
import org.joml.Vector4f;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.render.shader.SkyPreset;
import vanita.client.impl.util.render.shader.SkyShader;

import java.awt.Color;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's Skybox: the sky's shape and colour, the fog's colour and thickness, and the clouds. The hooks are in
 * MixinSkyRenderer (sky), MixinFogRenderer (fog) and MixinLevelRenderer (background, clouds and the sky shader).
 */
@AutoService(Module.class)
public class Skybox extends Module {
    private static Skybox INSTANCE;

    public enum Type { Vanilla, Flat, End }

    /** The sky shader's size: the screen divided by this. */
    public enum Quality {
        Full(1), Half(2), Quarter(4);

        private final int divisor;

        Quality(int divisor) {
            this.divisor = divisor;
        }
    }

    /** Vanilla's thick fog: it starts this share of the render distance away and ends at THICK_END of at most THICK_MAX blocks. */
    private static final float THICK_START = 0.05f;
    private static final float THICK_END = 0.5f;
    private static final float THICK_MAX = 192f;

    public final EnumSetting<Type> type = enm("Type", "Flat: one colour, no sun or stars. End: the End's sky", Type.Vanilla);
    public final BooleanSetting dense = bool("Dense", "Thick fog close to you that fully hides what is far away", false);
    public final ColorSetting fog = color("Fog", "Fog colour; its alpha is how much fog shows", () -> type.get() != Type.End, new Color(7, 5, 9, 162), true).shade(Shade.DEEP);
    public final ColorSetting sky = color("Sky", "Sky and background colour", () -> type.get() != Type.End, new Color(25, 27, 34), false).shade(Shade.DARKER);
    public final BooleanSetting stars = bool("Stars", "Boosts and renders brilliant stars in the sky", true);
    public final NumberSetting starBrightness = num("StarBrightness", "Brightness of stars in the sky", 0.0, 3.0, 1.2, 0.1, null, null).in(stars);
    public final BooleanSetting removeDarkDisc = bool("RemoveVoid", "Removes the dark void disc under the horizon", true);
    public final BooleanSetting sunset = bool("Sunset", "Custom aesthetic sunset and sunrise glow", true);
    public final ColorSetting sunsetColor = color("SunsetColor", "Colour of sunset and sunrise", sunset::get, new Color(255, 110, 160, 255), true).shade(Shade.SHIFT_BACK);
    public final BooleanSetting clouds = bool("Clouds", "Changes the clouds", false);
    public final NumberSetting height = num("Height", "Height of the clouds", 0, 320, 192, 1).in(clouds);
    public final ColorSetting cloudsColor = color("CloudsColor", "Colour of the clouds", Color.WHITE, true).shade(Shade.PALE).in(clouds);
    public final BooleanSetting shader = bool("Shader", "Draws an animated sky shader instead of the sky", false);
    public final EnumSetting<SkyPreset> preset = enm("Preset", "Which sky shader", SkyPreset.Aurora).in(shader);
    public final NumberSetting parallax = num("Parallax", "How much the sky follows the world: 1 fixes it in place, 0 pins it to the screen", 0, 1.5, 1.0, 0.05).in(shader);
    public final NumberSetting speed = num("Speed", "How fast the sky moves", 0.1, 3, 1.0, 0.1).in(shader);
    public final EnumSetting<Quality> quality = enm("Quality", "The size the sky is drawn at: the heavy ones need Half or Quarter", Quality.Half).in(shader);
    public final ColorSetting shaderColor = color("ShaderColor", "Tints the sky shader; white keeps its own colours", Color.WHITE, true).in(shader);
    public final GroupSetting dimensions = group("Dimensions");
    public final BooleanSetting overworld = bool("Overworld", "Works in the Overworld", true).in(dimensions);
    public final BooleanSetting nether = bool("Nether", "Works in the Nether", true).in(dimensions);
    public final BooleanSetting end = bool("End", "Works in the End", true).in(dimensions);

    public Skybox() {
        super("Skybox", "Changes the sky, the fog and the clouds", Category.RENDER);
        INSTANCE = this;
    }

    /** The module, while it is on in a world and in a dimension it works in; otherwise null. */
    private static Skybox on() {
        Skybox module = INSTANCE;
        if (module == null || !module.isEnabled() || MC.level == null) return null;
        ResourceKey<Level> dimension = MC.level.dimension();
        boolean works = dimension == Level.OVERWORLD ? module.overworld.get()
                : dimension == Level.NETHER ? module.nether.get() : module.end.get();
        return works ? module : null;
    }

    /** The sky to draw, or null to keep the dimension's own. */
    static DimensionType.Skybox shape(Type type, boolean overworld) {
        return switch (type) {
            case End -> DimensionType.Skybox.END;
            case Flat -> DimensionType.Skybox.NONE;
            case Vanilla -> overworld ? null : DimensionType.Skybox.NONE;
        };
    }

    /** The module, while its sky shader is on, can be drawn here and replaces the sky; otherwise null. */
    private static Skybox shaderOn() {
        Skybox module = on();
        if (module == null || !module.shader.get()) return null;
        return SkyShader.available(module.preset.get(), module.quality.get().divisor) ? module : null;
    }

    /** Whether the sky shader draws this frame: the frame graph adds its pass only then. */
    public static boolean shaderActive() {
        return shaderOn() != null;
    }

    /** The sky shader's frame pass: over the cleared main target, before the world. */
    public static void drawShader() {
        Skybox module = shaderOn();
        if (module == null) return;
        Camera camera = MC.gameRenderer.mainCamera();
        Color tint = module.shaderColor.get();
        SkyShader.draw(MC.gameRenderer.mainRenderTarget(), module.preset.get(), module.quality.get().divisor,
                tint.getRGB(), camera.yRot(), camera.xRot(), MC.options.fov().get(), module.parallax.getFloat(), module.speed.getFloat());
    }

    /** SkyRenderer.extractRenderState RETURN. */
    public static void applySky(SkyRenderState state) {
        Skybox module = on();
        if (module == null) return;
        DimensionType.Skybox shape = shape(module.type.get(), MC.level.dimension() == Level.OVERWORLD);
        if (shape != null) state.skybox = shape;
        // The shader is the sky: vanilla's sun, moon and stars are not drawn under it.
        if (shaderOn() != null) state.skybox = DimensionType.Skybox.NONE;
        Color color = module.sky.get();
        state.skyColor = new Vector3f(color.getRed() / 255f, color.getGreen() / 255f, color.getBlue() / 255f);

        if (module.removeDarkDisc.get()) {
            state.shouldRenderDarkDisc = false;
        }
        if (module.stars.get()) {
            state.starBrightness = module.starBrightness.getFloat();
        }
        if (module.sunset.get()) {
            Color sc = module.sunsetColor.get();
            state.sunriseAndSunsetColor = new Vector4f(sc.getRed() / 255f, sc.getGreen() / 255f, sc.getBlue() / 255f, sc.getAlpha() / 255f);
        }
    }

    /**
     * FogRenderer.setupFog RETURN. The fog shader mixes {@code fog * alpha}, so Dense makes the fog opaque: with the
     * colour's own alpha the far terrain would always show through.
     */
    public static void applyFog(FogData data) {
        Skybox module = on();
        if (module == null) return;
        Color color = module.fog.get();
        boolean dense = module.dense.get();
        data.color.set(color.getRed() / 255f, color.getGreen() / 255f, color.getBlue() / 255f, dense ? 1f : color.getAlpha() / 255f);
        if (!dense) return;
        float[] fog = denseFog(data.environmentalStart, data.environmentalEnd, data.renderDistanceEnd);
        data.environmentalStart = fog[0];
        data.environmentalEnd = fog[1];
    }

    /** Vanilla's thick fog over {@code distance} blocks; it never thins a closer one, like water's. */
    static float[] denseFog(float start, float end, float distance) {
        return new float[]{Math.min(start, distance * THICK_START), Math.min(end, Math.min(distance, THICK_MAX) * THICK_END)};
    }

    /** LevelRenderer.render's clear colour: what shows where nothing is drawn, the whole sky when it is flat. */
    public static Vector4f background(Vector4f vanilla) {
        Skybox module = on();
        if (module == null) return vanilla;
        Color color = module.sky.get();
        return new Vector4f(color.getRed() / 255f, color.getGreen() / 255f, color.getBlue() / 255f, 1f);
    }

    /** LevelRenderer.render HEAD. A dimension without clouds (a NaN height) keeps none. */
    public static void applyClouds(LevelRenderState state) {
        Skybox module = on();
        if (module == null || !module.clouds.get()) return;
        state.cloudColor = module.cloudsColor.get().getRGB();
        if (!Float.isNaN(state.cloudHeight)) state.cloudHeight = module.height.getFloat();
    }
}
