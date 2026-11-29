package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import vanita.client.impl.event.events.Render2DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.StringSetting;
import vanita.client.impl.util.render.shader.ImageTextures;
import vanita.client.impl.util.render.shader.NameTagOverlay;
import vanita.client.impl.util.render.shader.ShaderTarget;
import vanita.client.impl.util.render.shader.ShaderTargets;
import vanita.client.impl.util.render.shader.TargetRules;

import java.awt.Color;
import java.util.EnumSet;
import java.util.List;

/**
 * Entity ESP cut to each target's exact silhouette, through walls. Targets are marked for the
 * vanilla glowing pass (MixinEntityRenderer); EspShaderRenderer turns the silhouettes into the effect.
 */
@AutoService(Module.class)
public class Shader extends Module {
    public static Shader INSTANCE;

    /** Ordinals are sent to the shader: keep in sync with esp_composite.fsh. */
    public enum Mode { Solid, Rainbow, Gradient, Bloom, Custom }

    /** Ordinals are sent to the shader: keep in sync with esp_composite.fsh. */
    public enum Decorator { None, Dots, Grid }

    public final EnumSetting<Mode> mode = enm("Shader", "Solid colors, animated palettes or glow", Mode.Solid);
    public final NumberSetting range = num("Range", "Max distance for every target except crystals and items", 1, 256, 60, 1).withSuffix("m");
    public final NumberSetting lineWidth = num("LineWidth", "Outline thickness in pixels", 0.5f, 5.0f, 1.0f, 0.1f);
    public final BooleanSetting image = bool("Image", "Fill with a PNG from vanita/images", false);
    public final StringSetting file = str("File", "PNG file name inside vanita/images", "image.png").in(image);
    public final GroupSetting glow = group("Glow");
    public final NumberSetting glowQuality = num("Quality", "Bloom resolution; lower spreads wider and costs less", 0.25f, 1.0f, 1.0f, 0.05f).in(glow);
    public final NumberSetting glowWeight = num("Weight", "Bloom intensity", 0.1f, 5.0f, 1.0f, 0.1f).in(glow);
    public final BooleanSetting inner = bool("Inner", "Fill the inside of the silhouette", true);
    public final GroupSetting decorator = group("Decorator");
    public final EnumSetting<Decorator> decoratorType = enm("Type", "Pattern drawn in the fill", Decorator.None).in(decorator);
    public final NumberSetting decoratorRadius = num("Radius", "Pattern size in pixels", 1.0f, 20.0f, 5.0f, 0.5f).in(decorator);
    public final NumberSetting decoratorAlpha = num("Alpha", "Pattern opacity; the rest of the fill fades as it rises", 0.0f, 1.0f, 1.0f, 0.05f).in(decorator);
    public final GroupSetting colors = group("Colors");
    public final BooleanSetting smooth = bool("Smooth", "Soft outline edge", true).in(colors);
    public final ColorSetting fill = color("Fill", "Fill color", new Color(167, 123, 234, 100), true).in(colors);
    public final ColorSetting outline = color("Outline", "Outline color", new Color(167, 123, 234, 255), true).in(colors);
    public final GroupSetting targets = group("Targets");
    public final BooleanSetting hands = bool("Hands", "First-person hand and held item", false).in(targets);
    public final BooleanSetting crystals = bool("Crystals", "End crystals", true).in(targets);
    public final NumberSetting crystalRange = num("Range", "Max distance for crystals", 1, 256, 60, 1).withSuffix("m").in(crystals);
    public final BooleanSetting items = bool("Items", "Dropped items", false).in(targets);
    public final NumberSetting itemRange = num("Range", "Max distance for items", 1, 256, 30, 1).withSuffix("m").in(items);
    public final BooleanSetting animals = bool("Animals", "Every mob that is not a Hostile", false).in(targets);
    public final BooleanSetting hostiles = bool("Hostiles", "Hostile mobs", false).in(targets);
    public final BooleanSetting players = bool("Players", "Other players", true).in(targets);
    public final BooleanSetting exp = bool("Exp", "Experience orbs", false).in(targets);
    public final BooleanSetting pearls = bool("Pearls", "Thrown ender pearls", true).in(targets);
    public final BooleanSetting minecarts = bool("Minecarts", "All minecarts", false).in(targets);
    public final BooleanSetting dead = bool("Dead", "Keep dying mobs and players", false).in(targets);
    public final BooleanSetting nameTags = bool("NameTags", "Draw target nametags above the shader", true).in(targets);

    private TargetRules rules;

    public Shader() {
        super("Shader", "Fill, outline and glow on entities, through walls", Category.RENDER);
        INSTANCE = this;
        for (Setting<?> setting : List.<Setting<?>>of(range, crystals, crystalRange, items, itemRange,
                animals, hostiles, players, exp, pearls, minecarts, dead)) {
            setting.onChange(value -> rebuildRules());
        }
        rebuildRules();
        file.onChange(name -> ImageTextures.clear());
    }

    @Override
    public void onRender2D(Render2DEvent event) {
        if (nameTags.get()) NameTagOverlay.draw(event.context());
    }

    /** Module on; every render hook checks this first. */
    public static boolean active() {
        Shader module = INSTANCE;
        return module != null && module.isEnabled();
    }

    /** Per entity during extraction; {@code distanceSq} is the camera distance vanilla already computed. */
    public boolean wants(Entity entity, double distanceSq) {
        ShaderTarget target = ShaderTargets.classify(entity);
        if (target == null) return false;
        boolean dying = entity instanceof LivingEntity living && living.isDeadOrDying();
        return rules.accepts(target, distanceSq, dying);
    }

    private void rebuildRules() {
        EnumSet<ShaderTarget> enabled = EnumSet.noneOf(ShaderTarget.class);
        if (players.get()) enabled.add(ShaderTarget.PLAYER);
        if (crystals.get()) enabled.add(ShaderTarget.CRYSTAL);
        if (items.get()) enabled.add(ShaderTarget.ITEM);
        if (exp.get()) enabled.add(ShaderTarget.EXP);
        if (pearls.get()) enabled.add(ShaderTarget.PEARL);
        if (minecarts.get()) enabled.add(ShaderTarget.MINECART);
        if (hostiles.get()) enabled.add(ShaderTarget.HOSTILE);
        if (animals.get()) enabled.add(ShaderTarget.ANIMAL);
        rules = new TargetRules(enabled, squared(range), squared(crystalRange), squared(itemRange), dead.get());
    }

    private static double squared(NumberSetting setting) {
        double value = setting.getDouble();
        return value * value;
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
