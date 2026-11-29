package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.render.chams.ChamsBloom;
import vanita.client.impl.util.render.chams.ChamsMode;
import vanita.client.impl.util.render.chams.ChamsRenderTypes;
import vanita.client.impl.util.render.chams.ChamsRules;
import vanita.client.impl.util.render.chams.ChamsStyle;
import vanita.client.impl.util.render.chams.ChamsTarget;
import vanita.client.impl.util.render.chams.ChamsTargets;
import vanita.client.impl.util.render.chams.ChamsWireframe;
import vanita.client.impl.util.render.chams.PopGhosts;
import vanita.client.impl.util.render.chams.ShineMatrix;

import java.awt.Color;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's Chams: colour, wireframe, shine and glow over the models of the chosen entities, always through walls.
 * The style of each entity is decided once per frame at extraction (MixinEntityRenderer) and travels on its render
 * state (ChamsHolder); MixinLivingEntityRenderer and MixinEndCrystalRenderer submit the extra passes through
 * ChamsSubmit.
 */
@AutoService(Module.class)
public class Chams extends Module {
    public static Chams INSTANCE;

    private static boolean extracting;

    /** Pop's colours: both, or only one of PopFill and PopLine. */
    public enum PopWire { Both, Fill, Line }

    public final BooleanSetting culling = bool("Culling", "Hide the targets past their range entirely", false);
    public final BooleanSetting blend = bool("Blend", "Add the colours onto the scene instead of mixing them", false);
    public final BooleanSetting extraLayer = bool("ExtraLayer", "The second skin layer (hat, jacket, sleeves, pants) is part of the chams", true);
    public final NumberSetting lineWidth = num("LineWidth", "Wireframe thickness in pixels", 0.1f, 5.0f, 1.0f, 0.1f);
    public final BooleanSetting fade = bool("Fade", "Fade the fill and the wireframe out towards the edge of each target's range", false);
    public final NumberSetting fadeRadius = num("FadeRadius", "Share of the range drawn at full opacity", 1, 100, 75, 1).withSuffix("%").in(fade);
    public final BooleanSetting model = bool("Model", "Keep drawing the entity's own model", true);
    public final BooleanSetting xqz = bool("XQZ", "Draw the entity's own model through walls too", false).in(model);
    public final NumberSetting opacity = num("Opacity", "Opacity of the model through walls", 0, 100, 100, 1).withSuffix("%").in(xqz);
    public final BooleanSetting shine = bool("Shine", "The enchantment glint, with Vanita's texture, over the model", false);
    public final NumberSetting speed = num("Speed", "How fast the texture moves; Static stands it still", null, 0.0f, 2.0f, 0.5f, 0.05f, "Static", null).in(shine);
    public final NumberSetting strength = num("Strength", "Brightness of the texture", 0.0f, 1.0f, 1.0f, 0.05f).in(shine);
    public final NumberSetting progress = num("Progress", "Where the still texture stands", () -> speed.getDouble() <= 0.0,
            0, 100, 0, 1, null, null).withSuffix("%").in(shine);
    public final NumberSetting spread = num("Spread", "Size of the texture on the body", 1, 5, 1, 1).in(shine);
    public final BooleanSetting bloom = bool("Bloom", "Glow around the chams", false);
    public final NumberSetting radius = num("Radius", "How far the glow spreads", 1.0f, 20.0f, 8.0f, 0.5f).in(bloom);
    public final NumberSetting factor = num("Factor", "Glow intensity", 0.5f, 2.0f, 1.0f, 0.05f).in(bloom);
    public final NumberSetting overlap = num("Overlap", "How much glow stays over the chams themselves", 0.0f, 3.0f, 1.0f, 0.05f).in(bloom);
    public final GroupSetting targets = group("Targets");
    public final EnumSetting<ChamsMode> animals = enm("Animals", "Every mob that is not a Hostile", ChamsMode.Off).in(targets);
    public final EnumSetting<ChamsMode> hostiles = enm("Hostiles", "Hostile mobs", ChamsMode.Off).in(targets);
    public final EnumSetting<ChamsMode> players = enm("Players", "Other players", ChamsMode.Off).in(targets);
    public final EnumSetting<ChamsMode> self = enm("Self", "Your own player, when the camera is out of your head", ChamsMode.Off).in(targets);
    public final EnumSetting<ChamsMode> crystals = enm("Crystals", "End crystals", ChamsMode.Off).in(targets);
    public final BooleanSetting pop = bool("Pop", "A ghost of a player that pops a totem", false);
    public final EnumSetting<PopWire> popWire = enm("Wireframe", "Which of PopFill and PopLine the ghost uses", PopWire.Both).in(pop);
    public final BooleanSetting popExtraLayer = bool("ExtraLayer", "The ghost keeps the second skin layer", false).in(pop);
    public final BooleanSetting popEase = bool("Ease", "The ghost stays opaque longer, then fades fast", false).in(pop);
    public final BooleanSetting popDeath = bool("Death", "A player that dies leaves a ghost too", false).in(pop);
    public final BooleanSetting popAnimate = bool("Animate", "The ghost keeps the walking pose of the pop", true).in(pop);
    public final BooleanSetting popBoost = bool("Boost", "A wider stride, at a random speed, with empty hands", false).in(popAnimate);
    public final NumberSetting popTime = num("Time", "How long the ghost lasts", 0.0f, 5.0f, 1.0f, 0.1f).withSuffix("s").in(pop);
    public final NumberSetting popMotion = num("Motion", "How far the ghost moves up (or down) as it fades", -8.0f, 8.0f, 0.0f, 0.1f).withSuffix("b").in(pop);
    public final GroupSetting ranges = group("Ranges");
    public final NumberSetting playersRange = num("Players", "Max distance for players", 1, 300, 60, 1).withSuffix("m").in(ranges);
    public final NumberSetting crystalsRange = num("Crystals", "Max distance for end crystals", 1, 300, 60, 1).withSuffix("m").in(ranges);
    public final NumberSetting othersRange = num("Others", "Max distance for every mob", 1, 300, 60, 1).withSuffix("m").in(ranges);
    public final GroupSetting colors = group("Colors");
    public final BooleanSetting friends = bool("Friends", "Own colour for friends", false).in(colors);
    public final ColorSetting friendColor = color("Color", "Friend colour; the alpha still comes from Fill and Outline", new Color(85, 255, 255), false).shade(Shade.SHIFT).in(friends);
    public final ColorSetting fill = color("Fill", "Fill colour", new Color(935172607, true), true).in(colors);
    public final ColorSetting outline = color("Outline", "Wireframe colour", new Color(-4351489, true), true).shade(Shade.LIGHTER).in(colors);
    public final ColorSetting shineColor = color("Shine", "Shine colour; Strength sets how bright", new Color(2076023295, true), true).shade(Shade.PALE).in(colors);
    public final ColorSetting popFill = color("PopFill", "Ghost fill colour", new Color(935172607, true), true).shade(Shade.COMPLEMENT).in(colors);
    public final ColorSetting popLine = color("PopLine", "Ghost wireframe colour", new Color(12425727, true), true).shade(Shade.COMPLEMENT).in(colors);

    private ChamsRules rules;

    public Chams() {
        super("Chams", "Colour, wireframe, shine and glow over entity models", Category.RENDER);
        INSTANCE = this;
        for (Setting<?> setting : List.<Setting<?>>of(fade, fadeRadius, animals, hostiles, players, self, crystals,
                playersRange, crystalsRange, othersRange)) {
            setting.onChange(value -> rebuildRules());
        }
        rebuildRules();
        listen(PacketEvent.Receive.class, this::onPacketReceive);
    }

    /** Network thread: only queues the pop; PopGhosts.drain captures the ghost on the client thread. */
    private void onPacketReceive(PacketEvent.Receive event) {
        if (pop.get() && event.packet() instanceof ClientboundEntityEventPacket packet
                && (packet.getEventId() == EntityEvent.PROTECTED_FROM_DEATH
                || popDeath.get() && packet.getEventId() == EntityEvent.DEATH)) {
            PopGhosts.queue(packet);
        }
    }

    /** No ghost outlives the module. */
    @Override
    public void onDisable() {
        PopGhosts.clear();
    }

    /**
     * After the world, under the first-person hand; from MixinLevelRenderer just before the Render3DEvent. The
     * Bloom layer is shared with HoleESP and CrystalCircle: compositing it first keeps the Chams glow on Chams' own
     * settings, whatever order the modules' Render3D handlers run in.
     */
    public static void renderOverlays() {
        Chams module = INSTANCE;
        if (module == null || !module.isEnabled()) return;
        ChamsWireframe.draw();
        ChamsBloom.composite(module.radius.getFloat(), module.factor.getFloat(), module.overlap.getFloat());
    }

    /** Module on; every render hook checks this first. */
    public static boolean active() {
        Chams module = INSTANCE;
        return module != null && module.isEnabled();
    }

    /** Supplier of the vanita_shine TextureTransform: Speed, Spread and Progress are read when the render type is prepared. */
    public static Matrix4f shineMatrix() {
        Chams module = INSTANCE;
        if (module == null) return new Matrix4f();
        return ShineMatrix.matrix(Util.getMillis(), module.speed.getDouble(), module.spread.get().intValue(),
                module.progress.getDouble() / 100.0);
    }

    /**
     * True only during the "extract" section of LevelRenderer.renderLevel, from extractVisibleEntities to the
     * world border extraction (see MixinLevelRenderer). GUI previews (inventory, mount screens) extract through the same
     * EntityRenderer hook afterwards and must not get a style.
     */
    public static boolean extracting() {
        return extracting;
    }

    public static void setExtracting(boolean value) {
        extracting = value;
    }

    /** Culling on: {@code entity} is an enabled target past its range, seen from the camera at x, y, z. */
    public boolean culls(Entity entity, double x, double y, double z) {
        return culling.get() && rules.culls(ChamsTargets.classify(entity), entity.distanceToSqr(x, y, z));
    }

    /**
     * Per entity during extraction; {@code distanceSq} is the camera distance vanilla already computed.
     *
     * @return null when the entity gets no Chams this frame
     */
    public ChamsStyle style(Entity entity, double distanceSq) {
        if (!ChamsRenderTypes.ready()) return null;
        ChamsTarget target = ChamsTargets.classify(entity);
        float f = rules.fade(target, distanceSq);
        if (f <= 0f) return null;
        ChamsMode mode = mode(target);
        int fillColor = fill.getRGB();
        int lineColor = outline.getRGB();
        int shineRgb = shineColor.getRGB();
        if (friends.get() && target == ChamsTarget.PLAYER && entity instanceof Player player
                && Manager.FRIEND.contains(player.getGameProfile().name())) {
            fillColor = ChamsStyle.recolor(fillColor, friendColor.getRGB());
            lineColor = ChamsStyle.recolor(lineColor, friendColor.getRGB());
            shineRgb = friendColor.getRGB();
        }
        return new ChamsStyle(ChamsStyle.fadeAlpha(mode.fill(fillColor), f), ChamsStyle.fadeAlpha(mode.line(lineColor), f),
                ChamsStyle.shine(shineRgb, strength.getFloat()), lineWidth.getFloat(), opacity.getFloat() / 100f, flags());
    }

    /**
     * The Pop ghost's style: PopFill and PopLine (as Wireframe picks them) faded by {@code alpha}, with the module's
     * LineWidth, Blend and Bloom, but no vanilla model, no XQZ and no Shine; Pop's own ExtraLayer.
     *
     * @return null while the Chams cannot draw
     */
    public ChamsStyle popStyle(float alpha) {
        if (!ChamsRenderTypes.ready()) return null;
        int flags = (flags() & ~(ChamsStyle.MODEL | ChamsStyle.XQZ | ChamsStyle.SHINE | ChamsStyle.EXTRA))
                | (popExtraLayer.get() ? ChamsStyle.EXTRA : 0);
        ChamsMode mode = ChamsMode.valueOf(popWire.get().name());
        return new ChamsStyle(ChamsStyle.fadeAlpha(mode.fill(popFill.getRGB()), alpha),
                ChamsStyle.fadeAlpha(mode.line(popLine.getRGB()), alpha), 0, lineWidth.getFloat(), 0f, flags);
    }

    /** As in Mio, only other players leave a ghost. */
    public boolean popAccepts(Player player) {
        return pop.get() && player != MC.player;
    }

    private ChamsMode mode(ChamsTarget target) {
        return switch (target) {
            case SELF -> self.get();
            case PLAYER -> players.get();
            case CRYSTAL -> crystals.get();
            case HOSTILE -> hostiles.get();
            case ANIMAL -> animals.get();
        };
    }

    private int flags() {
        return (model.get() ? ChamsStyle.MODEL : 0)
                | (model.get() && xqz.get() ? ChamsStyle.XQZ : 0)
                | (blend.get() ? ChamsStyle.BLEND : 0)
                | (shine.get() && strength.getFloat() > 0f && ChamsRenderTypes.shineAvailable() ? ChamsStyle.SHINE : 0)
                | (bloom.get() ? ChamsStyle.BLOOM : 0)
                | (extraLayer.get() ? ChamsStyle.EXTRA : 0);
    }

    private void rebuildRules() {
        EnumSet<ChamsTarget> enabled = EnumSet.noneOf(ChamsTarget.class);
        for (ChamsTarget target : ChamsTarget.values()) {
            if (mode(target).on()) enabled.add(target);
        }
        EnumMap<ChamsTarget, Double> rangeSq = new EnumMap<>(ChamsTarget.class);
        rangeSq.put(ChamsTarget.PLAYER, squared(playersRange));
        rangeSq.put(ChamsTarget.CRYSTAL, squared(crystalsRange));
        rangeSq.put(ChamsTarget.HOSTILE, squared(othersRange));
        rangeSq.put(ChamsTarget.ANIMAL, squared(othersRange));
        rules = new ChamsRules(enabled, rangeSq, fade.get(), fadeRadius.getDouble());
    }

    private static double squared(NumberSetting setting) {
        double value = setting.getDouble();
        return value * value;
    }
}
