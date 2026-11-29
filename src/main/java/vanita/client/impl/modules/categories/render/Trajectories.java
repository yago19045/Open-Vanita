package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.entity.projectile.hurtingprojectile.WitherSkull;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownExperienceBottle;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.combat.AutoBowRelease;
import vanita.client.impl.management.Manager;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.render.TrajectorySimulator;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Draws where a projectile will land: the shot you are about to make and the ones in the air. Ported from Mio. */
@AutoService(Module.class)
public class Trajectories extends Module {
    public enum HitMode { Box, Ring }

    private static final int MAX_TICKS = 400;
    private static final int MAX_TRACKED = 256;
    private static final long TRAIL_SAMPLE_MS = 25L;

    public final NumberSetting lineWidth = num("LineWidth", "Width of the lines", 0.1f, 5.0f, 1.0f);
    public final BooleanSetting onlyOwn = bool("OnlyOwn", "Only your own shots", true);
    public final BooleanSetting predict = bool("Predict", "Draws the shot you are about to make", true);
    public final BooleanSetting airborne = bool("Airborne", "Draws the path of the projectiles already flying", false);
    public final BooleanSetting trail = bool("Trail", "Draws where the flying projectile has been", airborne::get, true);
    public final NumberSetting trailLength = num("TrailLength", "Points of the trail", () -> airborne.get() && trail.get(), 5, 400, 100);
    public final EnumSetting<HitMode> hitMode = enm("HitMode", "How the block the shot lands on is marked: a box, or a ring with spokes laid on the face it hits", HitMode.Box);
    public final NumberSetting ringRadius = num("RingRadius", "Radius of the ring, in blocks", () -> hitMode.get() == HitMode.Ring, 0.1, 1.0, 0.5, 0.05, null, null);
    public final NumberSetting ringSides = num("RingSides", "Corners of the ring", () -> hitMode.get() == HitMode.Ring, 3, 16, 8, 1, null, null);
    public final ColorSetting color = color("Color", "Line color", new Color(178, 120, 255, 190), true);
    private final GroupSetting targets = group("Targets");
    public final BooleanSetting bow = bool("Bow", "Bow arrows", true).in(targets);
    public final BooleanSetting crossbow = bool("Crossbow", "Crossbow bolts and rockets", true).in(targets);
    public final BooleanSetting trident = bool("Trident", "Tridents", true).in(targets);
    public final BooleanSetting pearls = bool("Pearls", "Ender pearls", true).in(targets);
    public final BooleanSetting exp = bool("Exp", "Experience bottles", true).in(targets);
    public final BooleanSetting others = bool("Others", "Potions, snowballs, eggs, fishing rods and the rest", true).in(targets);

    private final TrajectorySimulator simulator = new TrajectorySimulator();
    private final Map<Integer, List<Vec3>> trails = new LinkedHashMap<>();
    private ClientLevel trailLevel;
    private long lastSampleMs;
    private Vec3 previousVelocity = Vec3.ZERO;
    private float previousBowPower;

    public Trajectories() {
        super("Trajectories", "Draws the path of projectiles and of your next shot", Category.RENDER);
    }

    @Override
    public void onDisable() {
        trails.clear();
        trailLevel = null;
        previousVelocity = Vec3.ZERO;
        previousBowPower = 0f;
    }

    /** The start of the tick: what the shooter's motion and the bow's pull were, to blend with the partial tick. */
    @Override
    public void onTick() {
        if (MC.player == null || MC.level == null) return;
        Player player = MC.player;
        previousVelocity = player.getDeltaMovement();
        previousBowPower = player.isUsingItem() && player.getUseItem().getItem() instanceof BowItem
                ? BowItem.getPowerForTime(player.getTicksUsingItem()) : 0f;
        refreshLevel(MC.level);
    }

    private TrajectorySimulator.Targets enabled() {
        return new TrajectorySimulator.Targets(bow.get(), crossbow.get(), trident.get(), pearls.get(), exp.get(), others.get());
    }

    private boolean traces(Entity entity, TrajectorySimulator.Targets enabled) {
        Player local = MC.player;
        if (entity instanceof Player) return predict.get() && (entity == local || !onlyOwn.get());
        if (!(entity instanceof Projectile projectile) || entity instanceof WitherSkull || !airborne.get()) return false;
        if (onlyOwn.get() && projectile.getOwner() != local) return false;
        if (entity instanceof ThrownEnderpearl) return enabled.pearls();
        if (entity instanceof ThrownExperienceBottle) return enabled.exp();
        if (entity instanceof ThrownTrident) return enabled.trident();
        if (entity instanceof AbstractArrow) return enabled.bow() || enabled.crossbow();
        return enabled.others();
    }

    private InteractionHand launchHand(Player player, TrajectorySimulator.Targets enabled) {
        if (player.isUsingItem() && enabled.item(player.getUseItem().getItem())) return player.getUsedItemHand();
        return enabled.item(player.getMainHandItem().getItem()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        ClientLevel level = MC.level;
        Player local = MC.player;
        if (level == null || local == null) return;
        refreshLevel(level);
        float partial = event.getDelta();
        TrajectorySimulator.Targets enabled = enabled();
        long now = System.currentTimeMillis();
        boolean sample = now - lastSampleMs >= TRAIL_SAMPLE_MS;
        if (sample) lastSampleMs = now;

        List<Path> paths = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (!traces(entity, enabled)) continue;
            boolean predicted = entity instanceof Player;
            if (entity instanceof Projectile) {
                if (!simulator.fromProjectile(entity, partial)) continue;
            } else if (entity instanceof Player player) {
                ItemStack stack = player.getItemInHand(launchHand(player, enabled));
                if (!simulator.fromItem(player, stack, enabled, bowPower(player, partial), shooterMotion(player, partial),
                        releasePower(), partial)) continue;
            }
            Path path = new Path();
            path.simulate(simulator);
            if (!predicted && trail.get()) path.trail = sampleTrail(entity, sample, partial);
            paths.add(path);
        }
        if (paths.isEmpty()) return;

        PoseStack stack = event.getMatrix();
        Color base = color.get();
        Color fill = new Color(base.getRed(), base.getGreen(), base.getBlue(), Math.min(base.getAlpha(), 60));
        float width = lineWidth.getFloat();
        try (LineRenderer lines = LineRenderer.begin(stack)) {
            for (Path path : paths) {
                polyline(lines, path.trail, null, base, width);
                polyline(lines, path.points, path.trail.isEmpty() ? null : path.trail.getLast(), base, width);
                if (path.blockHit == null) continue;
                if (hitMode.get() == HitMode.Ring) ring(lines, path.hitPos, path.hitFace, base.getRGB(), width);
                else lines.box(path.blockHit, base.getRGB(), width);
            }
        }
        try (FillRenderer fills = FillRenderer.begin(stack)) {
            for (Path path : paths) {
                if (path.blockHit != null && hitMode.get() == HitMode.Box) fills.box(path.blockHit, fill.getRGB());
                if (path.entityHit != null) fills.box(path.entityHit.getBoundingBox(), fill.getRGB());
            }
        }
    }

    /**
     * A ring laid on the face the shot hits: the outer polygon, a small one in its middle, and a spoke from each corner
     * of one to the same corner of the other.
     */
    private void ring(LineRenderer lines, Vec3 center, Direction face, int argb, float width) {
        Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        Vec3 u = face.getAxis() == Direction.Axis.Y ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0).cross(normal).normalize();
        Vec3 v = normal.cross(u).normalize();
        Vec3 origin = center.add(normal.scale(0.01));
        int sides = ringSides.getInt();
        double outer = ringRadius.getDouble();
        double inner = outer * 0.3;
        Vec3 outerPrev = null;
        Vec3 innerPrev = null;
        for (int i = 0; i <= sides; i++) {
            double angle = Math.PI * 2.0 * i / sides;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            Vec3 o = origin.add(u.scale(cos * outer)).add(v.scale(sin * outer));
            Vec3 n = origin.add(u.scale(cos * inner)).add(v.scale(sin * inner));
            if (outerPrev != null) {
                lines.line(outerPrev.x, outerPrev.y, outerPrev.z, o.x, o.y, o.z, argb, width);
                lines.line(innerPrev.x, innerPrev.y, innerPrev.z, n.x, n.y, n.z, argb, width);
            }
            if (i < sides) lines.line(n.x, n.y, n.z, o.x, o.y, o.z, argb, width);
            outerPrev = o;
            innerPrev = n;
        }
    }

    private static void polyline(LineRenderer lines, List<Vec3> points, Vec3 previous, Color color, float width) {
        for (Vec3 point : points) {
            if (previous != null) lines.line(previous.x, previous.y, previous.z, point.x, point.y, point.z, color.getRGB(), width);
            previous = point;
        }
    }

    private double bowPower(Player player, float partial) {
        double current = BowItem.getPowerForTime(player.getTicksUsingItem());
        double before = player == MC.player ? previousBowPower : current;
        return Mth.lerp(partial, before, current);
    }

    /** The pull a bow that is not drawn shows: AutoBowRelease's, else a full one. */
    private static double releasePower() {
        AutoBowRelease auto = (AutoBowRelease) Manager.MODULE.getModuleByName("AutoBowRelease");
        return auto != null && auto.isEnabled() ? BowItem.getPowerForTime(auto.delay.getInt()) : 1.0;
    }

    private Vec3 shooterMotion(Player player, float partial) {
        Vec3 motion = player.getDeltaMovement();
        if (player != MC.player) return motion;
        return new Vec3(Mth.lerp(partial, previousVelocity.x, motion.x), Mth.lerp(partial, previousVelocity.y, motion.y),
                Mth.lerp(partial, previousVelocity.z, motion.z));
    }

    private List<Vec3> sampleTrail(Entity entity, boolean sample, float partial) {
        List<Vec3> points = trails.get(entity.getId());
        if (points == null) {
            if (trails.size() >= MAX_TRACKED) trails.remove(trails.keySet().iterator().next());
            points = new ArrayList<>();
            trails.put(entity.getId(), points);
        }
        if (sample) points.add(entity.getPosition(partial));
        int limit = Math.max(5, Math.min(400, trailLength.getInt()));
        while (points.size() > limit) points.removeFirst();
        return points;
    }

    private void refreshLevel(ClientLevel level) {
        if (trailLevel != level) {
            trails.clear();
            trailLevel = level;
        }
        trails.keySet().removeIf(id -> level.getEntity(id) == null);
    }

    private static final class Path {
        private final List<Vec3> points = new ArrayList<>();
        private List<Vec3> trail = Collections.emptyList();
        private AABB blockHit;
        private Vec3 hitPos;
        private Direction hitFace;
        private Entity entityHit;

        private void simulate(TrajectorySimulator simulator) {
            add(simulator);
            for (int tick = 0; tick < MAX_TICKS; tick++) {
                HitResult hit = simulator.step();
                if (hit != null) {
                    if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
                        Direction.Axis axis = block.getDirection().getAxis();
                        blockHit = new AABB(hit.getLocation(), hit.getLocation()).inflate(axis == Direction.Axis.X ? 0.0 : 0.25,
                                axis == Direction.Axis.Y ? 0.0 : 0.25, axis == Direction.Axis.Z ? 0.0 : 0.25);
                        hitPos = hit.getLocation();
                        hitFace = block.getDirection();
                        points.add(hit.getLocation());
                    } else if (hit instanceof EntityHitResult entity) {
                        entityHit = entity.getEntity();
                        points.add(hit.getLocation());
                    }
                    break;
                }
                add(simulator);
            }
        }

        private void add(TrajectorySimulator simulator) {
            points.add(new Vec3(simulator.position.x, simulator.position.y, simulator.position.z));
        }
    }
}
