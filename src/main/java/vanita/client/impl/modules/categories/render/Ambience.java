package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.client.Camera;
import net.minecraft.client.ClientClockManager;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.Holder;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.theme.Shade;

import java.awt.Color;
import java.util.Calendar;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's Ambience: the world's brightness, time of day and weather, client side only. The hooks are in
 * MixinLightmapRenderStateExtractor (Gamma, Screen), MixinEntityRenderer (Sky), MixinBiome, MixinLevel,
 * MixinClientLevel and MixinWeatherEffectRenderer (weather), MixinClientPacketListener (time) and MixinFogRenderer (FogRange).
 */
@AutoService(Module.class)
public class Ambience extends Module {

    public static Ambience INSTANCE;

    /** Amplifier of the night vision Potion mode gives, so a real night vision potion is never removed. */
    private static final int POTION_AMPLIFIER = 68;

    /** Vanilla's bolt: 0.45, 0.45, 0.5 at 0.3 alpha. */
    private static final Color BOLT_COLOR = new Color(115, 115, 128, 77);

    public enum Brightness { Screen, Gamma, Sky, Potion, None }

    public enum Weather {
        Clear(Biome.Precipitation.NONE),
        Snow(Biome.Precipitation.SNOW),
        Rain(Biome.Precipitation.RAIN),
        Dusty(Biome.Precipitation.NONE),
        Cherry(Biome.Precipitation.NONE);

        public final Biome.Precipitation precipitation;

        Weather(Biome.Precipitation precipitation) {
            this.precipitation = precipitation;
        }
    }

    public final EnumSetting<Brightness> brightness = enm("Brightness", "Screen: one colour everywhere. Gamma: bright lightmap. Sky: entities get at least LightLevel sky light. Potion: night vision", Brightness.Gamma);
    public final NumberSetting gamma = num("Gamma", "How bright Gamma makes the world", () -> brightness.get() == Brightness.Gamma, 1.0, 100.0, 16.0);
    public final ColorSetting color = color("Color", "The world's colour in Screen mode", () -> brightness.get() == Brightness.Screen, new Color(255, 255, 255), false);
    public final NumberSetting lightLevel = num("LightLevel", "Least sky light entities get in Sky mode", () -> brightness.get() == Brightness.Sky, 1, 15, 1, 1, null, null);
    public final BooleanSetting worldTime = bool("WorldTime", "Sets the time of day", false);
    public final BooleanSetting sync = bool("Sync", "Follows your PC's clock", worldTime::get, false);
    public final NumberSetting time = num("Time", "Time of day, 0h is midnight", () -> worldTime.get() && !sync.get(), 0.0, 24.0, 0.0).withSuffix("h");
    public final BooleanSetting worldWeather = bool("WorldWeather", "Sets the weather", false);
    public final EnumSetting<Weather> weather = enm("Weather", "Dusty: ash in the air. Cherry: cherry petals falling like snow", worldWeather::get, Weather.Clear);
    public final BooleanSetting force = bool("Force", "Rain, snow or petals in every biome and under roofs too", worldWeather::get, false);
    public final NumberSetting amount = num("Amount", "How much ash or how many petals", () -> worldWeather.get() && (weather.get() == Weather.Dusty || weather.get() == Weather.Cherry), 0.0, 1.0, 1.0);

    public final BooleanSetting lightning = bool("Lightning", "Changes the lightning bolts: how long they stay, how many KillEffects spawns and their colour", false);
    public final NumberSetting lightningLife = num("Lifetime", "How many ticks a bolt stays on screen", 1, 100, 10, 1).in(lightning);
    public final NumberSetting lightningBolts = num("Bolts", "How many bolts KillEffects spawns at once; replaces its Thunders", 1, 10, 1, 1).in(lightning);
    public final ColorSetting lightningColor = color("BoltColor", "Colour of the bolts; its alpha is how solid they are", BOLT_COLOR, true).shade(Shade.PALE).in(lightning);

    public final BooleanSetting fogRange = bool("FogRange", "Sets how far away the distance fog is; water, lava and blindness fog stay", false);
    public final NumberSetting fogStart = num("Start", "Blocks from you where the fog begins", 0, 1024, 32, 1).in(fogRange);
    public final NumberSetting fogEnd = num("End", "Blocks from you where the fog hides everything", 1, 1024, 128, 1).in(fogRange);

    private Brightness applied;

    private final WorldTimeClock clock = new WorldTimeClock();

    public Ambience() {
        super("Ambience", "Changes several ambient things.", Category.RENDER);
        INSTANCE = this;
    }

    @Override
    public void onDisable() {
        removePotion();
        applied = null;
        clock.release(MC.level);
    }

    @Override
    public void onTick() {
        if (MC.player == null || MC.level == null) return;
        if (applied != brightness.get()) {
            if (applied == Brightness.Potion) removePotion();
            applied = brightness.get();
        }
        if (brightness.get() == Brightness.Potion && !MC.player.hasEffect(MobEffects.NIGHT_VISION)) {
            MC.player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, -1, POTION_AMPLIFIER, false, false, false));
        }
        if (worldTime.get()) clock.hold(MC.level, dayTime());
        else clock.release(MC.level);
    }

    private void removePotion() {
        if (MC.player == null) return;
        MobEffectInstance effect = MC.player.getEffect(MobEffects.NIGHT_VISION);
        if (effect != null && effect.getAmplifier() == POTION_AMPLIFIER) MC.player.removeEffect(MobEffects.NIGHT_VISION);
    }

    /** The day time to show: the PC's clock with Sync, Time otherwise. */
    public long dayTime() {
        if (!sync.get()) return dayTime(time.get().floatValue());
        Calendar now = Calendar.getInstance();
        return dayTime(now.get(Calendar.HOUR_OF_DAY) + now.get(Calendar.MINUTE) / 60f);
    }

    /** Hours on a clock to Minecraft day time: 0h is midnight (18000), 6h sunrise (24000). */
    static long dayTime(float hours) {
        return (long) (hours * 1000f + 18000f);
    }

    public boolean active() {
        return isEnabled() && MC.level != null && MC.player != null;
    }

    public static Ambience on() {
        return INSTANCE != null && INSTANCE.active() ? INSTANCE : null;
    }

    /** Brightness mode while the module is on in a world, otherwise None. */
    public static Brightness brightnessMode() {
        Ambience a = on();
        return a == null ? Brightness.None : a.brightness.get();
    }

    /** The weather to force, or null to leave the world's own. */
    public static Weather weatherOverride() {
        Ambience a = on();
        return a == null || !a.worldWeather.get() ? null : a.weather.get();
    }

    /** Rain or snow everywhere, roofs and dry biomes included. */
    public static boolean weatherForced() {
        Ambience a = on();
        return a != null && a.worldWeather.get() && a.force.get();
    }

    /** How many ticks a bolt stays, or -1 to leave vanilla's. */
    public static int lightningLifetime() {
        Ambience a = on();
        return a == null || !a.lightning.get() ? -1 : a.lightningLife.getInt();
    }

    /** How many bolts KillEffects spawns: Bolts with Lightning on, {@code fallback} otherwise. */
    public static int lightningBolts(int fallback) {
        Ambience a = on();
        return a == null || !a.lightning.get() ? fallback : a.lightningBolts.getInt();
    }

    /** The bolts' red, green, blue and alpha, 0 to 1: Vanilla's unless Lightning is on. */
    public static float[] lightningRgba() {
        Ambience a = on();
        return rgba(a == null || !a.lightning.get() ? BOLT_COLOR : a.lightningColor.get());
    }

    /** FogRenderer.setupFog RETURN: the distance fog from Start to End blocks while FogRange is on. */
    public static void applyFogRange(FogData data) {
        applyFogRange(data, null);
    }

    public static void applyFogRange(FogData data, Camera camera) {
        Ambience a = on();
        if (a == null || !a.fogRange.get()) return;
        if (camera != null) {
            if (camera.getFluidInCamera() != FogType.NONE) return;
            if (camera.entity() instanceof LivingEntity living && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS))) return;
        }
        float[] range = fogRange(a.fogStart.get().doubleValue(), a.fogEnd.get().doubleValue());
        data.renderDistanceStart = range[0];
        data.renderDistanceEnd = range[1];
        data.environmentalStart = range[0];
        data.environmentalEnd = range[1];
        if (data.skyEnd < range[1]) data.skyEnd = range[1];
    }

    /** Start and end of the fog in blocks; start stays a block below end so the shader never divides by zero. */
    static float[] fogRange(double start, double end) {
        float far = (float) end;
        return new float[]{Math.min((float) start, far - 1f), far};
    }

    static float[] rgba(Color color) {
        return new float[]{color.getRed() / 255f, color.getGreen() / 255f, color.getBlue() / 255f, color.getAlpha() / 255f};
    }

    /** The server's clock updates, without the one WorldTime is holding. */
    public static Map<Holder<WorldClock>, ClockNetworkState> clockUpdates(ClientClockManager clocks, long gameTime, Map<Holder<WorldClock>, ClockNetworkState> updates) {
        return INSTANCE == null ? updates : INSTANCE.clock.filter(clocks, gameTime, updates);
    }
}
