package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.modules.categories.misc.ChestSwap;
import vanita.client.impl.modules.categories.movement.FakeFly;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.InventoryActions;
import vanita.client.impl.util.player.MaceUtil;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.render.LineRenderer;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Flies after the target holding forward: right after a hit it rises to FallDistance over the target, and once
 * AttackDelay has passed it dives straight at the target's eyes (led by PredictTicks, aimed behind a shield) and
 * smashes it on the way down. The aim always goes for a spot the player can see; with none it rises over the target,
 * or straight up. Runs at LocalPlayer.tick HEAD, before the tick's movement packet: the steer turns only the move and
 * the packet, the camera stays yours.
 */
@AutoService(Module.class)
public class AutoMace extends Module {
    private static AutoMace INSTANCE;

    public enum Sorting { Crosshair, Distance, Health }

    /** How far behind a shield the dive aims. */
    static final double SHIELD_OFFSET = 0.8;

    public final NumberSetting attackDelay = num("AttackDelay", "Longest it climbs after a hit before diving again; up at the top it dives sooner", 0, 3000, 1000, 50, null, null).withSuffix("ms");
    public final BooleanSetting autoFakeFly = bool("AutoFakeFly", "Turns FakeFly on", true);
    public final BooleanSetting autoSprint = bool("AutoSprint", "Sprints while following", true);
    public final BooleanSetting chestSwap = bool("ChestSwap", "Wearing an elytra: the chestplate goes on as the dive closes in, so the server stops the glide before the smash, and the elytra back on after", true);
    public final NumberSetting fallDistance = num("FallDistance", "How high over the target it climbs", 0, 300, 40, 1, null, null).withSuffix("b");
    public final BooleanSetting friends = bool("Friends", "Also follows friends", false);
    public final NumberSetting hitRange = num("HitRange", "Reach for the smash", 1, 6, 3, 0.1, null, null).withSuffix("b");
    public final BooleanSetting ignoreNakeds = bool("IgnoreNakeds", "Skips players with no armor", false);
    public final NumberSetting minFall = num("MinFall", "Fall needed before it smashes", 0, 20, 1.6, 0.1, null, null).withSuffix("b");
    public final BooleanSetting onlyFlying = bool("OnlyFlying", "Only works while gliding", false);
    public final BooleanSetting pauseEat = bool("PauseEat", "While you eat it stops diving and stays up over the target", true);
    public final NumberSetting predictTicks = num("PredictTicks", "How many ticks ahead of the target it aims", 0, 10, 2, 1, null, null);
    public final NumberSetting range = num("Range", "How far a target may be", 0, 300, 40, 1, null, null).withSuffix("m");
    public final BooleanSetting render = bool("Render", "Outlines the target", true);
    public final ColorSetting color = color("Color", "Outline colour", render::get, new Color(189, 153, 255, 200), true);
    public final BooleanSetting rotate = bool("Rotate", "Aims the hit", true);
    public final EnumSetting<Sorting> sorting = enm("Sorting", "Which target goes first", Sorting.Crosshair);
    public final EnumSetting<MaceUtil.Swap> swap = enm("Swap", "How the mace gets to the hand", MaceUtil.Swap.Silent);
    public final BooleanSetting swing = bool("Swing", "Swings the hand", true);
    public final BooleanSetting wallHit = bool("WallHit", "Hits through blocks when the target is in reach", true);

    /** The chest's inventory menu slot. */
    private static final int CHEST_MENU = 6;

    private Entity target;
    /** AutoMace put the chestplate on over the elytra and owes the elytra back. */
    private boolean woreChestplate;
    private boolean steering;
    private float steerYaw;
    private float steerPitch;
    private boolean diving;
    /** {@link #lastHit} as of the last tick: a dive runs on while it hasn't changed. */
    private long diveFor;
    private boolean holdingForward;
    private long lastHit;
    private double lastY = Double.NaN;
    private double descent;
    private boolean closing;
    private boolean eatHold;
    private int strikes;
    private Approach approach;
    private int approachFor = Integer.MIN_VALUE;
    private int approachTick;
    private Vec3 stuckAt;
    private int stuckSince;
    private final List<Vec3> bannedWays = new ArrayList<>();
    private long bannedUntil;

    /** Ticks climbing without moving a block before the way in is dropped for {@code BAN_MS}. */
    static final int STUCK_TICKS = 30;
    /** How near the way's top counts as there (at most 30% of a short way's length). */
    static final double TOP_REACHED = 2.5;
    static final long BAN_MS = 5000L;

    /** A dive line: the strike spot ({@code feet}, {@code eye} the player's there), up along {@code way} for {@code length}. */
    record Approach(Vec3 feet, Vec3 way, double length, Vec3 eye, boolean roomy) {
        Vec3 top() {
            return feet.add(way.scale(length));
        }
    }

    /** The dive's angles over the horizon besides straight down; the smash only asks for the fall, not the angle. */
    static final double[] ELEVATIONS = {80.0, 70.0, 60.0, 50.0, 40.0, 30.0};

    /**
     * The ways in, as unit vectors from the target up to where the dive comes from: straight down first, then each
     * elevation with eight headings, the one at {@code towardYaw} (radians, atan2 of z and x) first.
     */
    static List<Vec3> approaches(double towardYaw) {
        List<Vec3> out = new ArrayList<>();
        out.add(new Vec3(0.0, 1.0, 0.0));
        for (double elevation : ELEVATIONS) {
            double rad = Math.toRadians(elevation);
            double flat = Math.cos(rad);
            for (int i = 0; i < 8; i++) {
                int step = (i + 1) / 2 * (i % 2 == 1 ? 1 : -1);
                double heading = towardYaw + step * Math.PI / 4.0;
                out.add(new Vec3(Math.cos(heading) * flat, Math.sin(rad), Math.sin(heading) * flat));
            }
        }
        return out;
    }

    public AutoMace() {
        super("AutoMace", "Follows the target, climbs after each hit and dives back down with the mace", Category.COMBAT);
        INSTANCE = this;
    }

    /** Following someone: KillAura, ElytraFly and AutoLaunch leave the player to it. */
    public static boolean engaged() {
        AutoMace module = INSTANCE;
        return module != null && module.isEnabled() && module.steering;
    }

    public static boolean steering() {
        return engaged();
    }

    /** MixinLivingEntity, travel HEAD: {yaw, pitch} the move goes with, or null. */
    public static float[] steer() {
        AutoMace module = INSTANCE;
        return module != null && module.isEnabled() && module.steering ? new float[]{module.steerYaw, module.steerPitch} : null;
    }

    /** Diving into reach: FakeFly holds its elytra pulses so the server sees no glide when the smash lands. */
    public static boolean closing() {
        AutoMace module = INSTANCE;
        return module != null && module.isEnabled() && module.closing;
    }

    /** Eating up high: FakeFly holds its rockets, the silent swap to one would stop the eating on the server. */
    public static boolean eatHold() {
        AutoMace module = INSTANCE;
        return module != null && module.isEnabled() && module.eatHold;
    }

    /** How far under the climb height the eating already counts as up there. */
    static final double EAT_SLACK = 4.0;

    static boolean highEnough(double above, double climb) {
        return above >= climb - EAT_SLACK;
    }

    /** How far past HitRange the elytra pulses already stop on the way down. */
    static final double CLOSE_MARGIN = 6.0;

    /**
     * Whether it dives this tick. A dive begun runs on until the next hit: leaving the top on the way down would turn
     * it back up for what is left of the AttackDelay, and the burning rocket, pushing along the aim, stops the fall dead.
     */
    static boolean dives(boolean diving, boolean eating, boolean delayDone, boolean atTop) {
        return !eating && (diving || delayDone || atTop);
    }

    static boolean holdsGlide(boolean diving, double descent, double minFall, double reach, double hitRange, double margin) {
        return diving && descent >= minFall && reach <= hitRange + margin;
    }

    public static boolean enabledNow() {
        AutoMace module = INSTANCE;
        return module != null && module.isEnabled();
    }

    @Override
    public void onEnable() {
        target = null;
        steering = false;
        diving = false;
        // It starts by climbing: a dive from the ground never falls far enough to smash.
        lastHit = System.currentTimeMillis();
        strikes = 0;
        approach = null;
        approachFor = Integer.MIN_VALUE;
        stuckAt = null;
        bannedWays.clear();
        lastY = Double.NaN;
        descent = 0.0;
        closing = false;
        eatHold = false;
    }

    @Override
    public void onDisable() {
        idle();
        FakeFly fakeFly = FakeFly.get();
        if (fakeFly != null && fakeFly.isEnabled()) fakeFly.disable();
        target = null;
    }

    /** MixinLocalPlayer, LocalPlayer.tick HEAD, before FakeFly. */
    public static void preTick() {
        AutoMace module = INSTANCE;
        if (module != null && module.isEnabled()) module.tick();
    }

    private void tick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null || MC.getConnection() == null || player.isDeadOrDying()
                || onlyFlying.get() && !player.isFallFlying()) {
            idle();
            return;
        }
        trackDescent(player);
        MaceUtil.Weapon mace = MaceUtil.find(player, MaceUtil::isMace, swap.get());
        List<Entity> targets = targets(player);
        if (targets.isEmpty() || mace == null) {
            target = null;
            idle();
            return;
        }
        FakeFly fakeFly = FakeFly.get();
        if (fakeFly != null && !fakeFly.isEnabled() && autoFakeFly.get()) {
            fakeFly.enable();
        }
        target = targets.getFirst();

        // Eating: no dive, it climbs back over the target and waits up there.
        boolean eating = pauseEat.get() && player.isUsingItem() && player.getUseItem().has(DataComponents.CONSUMABLE);
        if (eating) lastHit = System.currentTimeMillis();
        eatHold = eating && highEnough(player.getY() - target.getY(), fallDistance.getDouble());

        // The smash: the first target within reach on the way down.
        Vec3 eye = player.getEyePosition();
        for (Entity entity : targets) {
            if (eating) break;
            if (MaceUtil.reach(eye, entity.getBoundingBox()) > hitRange.getDouble()) continue;
            if (descent < minFall.getDouble()) {
                // In reach without the fall for a smash: back up for another dive instead of bumping into them.
                if (diving || System.currentTimeMillis() - lastHit >= attackDelay.getDouble()) lastHit = System.currentTimeMillis();
            } else if (!waitsForChestplate(player) && smashReady(player) && MaceUtil.strike(player, entity, mace, swap.get(), rotate.get(), swing.get(), hitRange.getDouble(), !wallHit.get())) {
                lastHit = System.currentTimeMillis();
                descent = 0.0;
                strikes++;
                target = entity;
            }
            break;
        }

        // Up at the way's top it dives at once: waiting there out the AttackDelay only circles around the point.
        boolean atTop = approach != null && approachFor == target.getId() && player.position().distanceTo(approach.top()) < Math.min(TOP_REACHED, approach.length() * 0.3);
        diving = dives(diving && diveFor == lastHit, eating, System.currentTimeMillis() - lastHit >= attackDelay.getDouble(), atTop);
        diveFor = lastHit;
        unstick(player);
        double margin = approach != null && approachFor == target.getId() ? closeMargin(approach.way().y) : CLOSE_MARGIN;
        closing = holdsGlide(diving, descent, minFall.getDouble(), MaceUtil.reach(eye, target.getBoundingBox()), hitRange.getDouble(), margin);
        swapChest(player);
        Vec3 aim = aim(player, targets);
        if (aim == null) {
            idle();
            return;
        }
        float[] rotation = RotationMath.rotation(eye.x, eye.y, eye.z, aim.x, aim.y, aim.z);
        steerYaw = rotation[0];
        steerPitch = Mth.clamp(rotation[1], -90f, 90f);
        steering = true;
        MC.options.keyUp.setDown(true);
        holdingForward = true;
        if (autoSprint.get()) player.setSprinting(true);
        AimArbiter.request(this, AimArbiter.AUTO_MACE, steerYaw, steerPitch);
    }

    /** Where to fly this tick: the first target with a visible spot, else over one, else straight up; null for nowhere. */
    private Vec3 aim(LocalPlayer player, List<Entity> targets) {
        Vec3 feet = player.position();
        double rise = 0.5 + fallDistance.getDouble();
        // A planned way in: up its line as high as the player sees it, then down it, beside the target when its head is covered.
        for (Entity entity : targets) {
            Approach way = approach(player, entity);
            if (way == null) continue;
            Vec3 point = diving ? (clear(player, player.getEyePosition(), way.eye()) ? way.eye() : null) : entry(player, way);
            if (point != null) {
                target = entity;
                return point;
            }
            break;
        }
        for (Entity entity : targets) {
            Vec3 spot = visibleSpot(player, lead(entity), feet);
            if (spot == null) continue;
            target = entity;
            return diving ? spot : spot.add(0.0, rise, 0.0);
        }
        for (Entity entity : targets) {
            Vec3 over = lead(entity).add(0.0, rise, 0.0);
            if (clear(player, feet, over)) {
                target = entity;
                return over;
            }
        }
        Vec3 up = player.getEyePosition().add(0.0, 10.0, 0.0);
        return clear(player, feet, up) ? up : null;
    }

    /** {@link #plan}, kept for four ticks per target. */
    private Approach approach(LocalPlayer player, Entity entity) {
        if (entity.getId() != approachFor || player.tickCount - approachTick >= 4 || player.tickCount < approachTick) {
            // The way taken stays while it still works: replanning from where the player is now would turn the
            // heading under the glide and fly it in circles.
            Approach kept = entity.getId() == approachFor && approach != null ? keep(player, entity, approach) : null;
            approach = kept != null ? kept : plan(player, entity);
            approachFor = entity.getId();
            approachTick = player.tickCount;
        }
        return approach;
    }

    /** Room the dive line keeps around the player, so the fall's bend doesn't scrape the blocks beside it. */
    static final double ROOM = 0.6;
    /** The least room for a squeezed way in, used only when no roomy one exists. */
    static final double TIGHT = 0.1;

    /**
     * The way in: for each heading of {@link #approaches}, the strike spot is the first point out from the target's
     * centre whose eyes are HitRange - 0.3 from its box (the hit goes off at HitRange, nothing nearer is needed), or
     * a block nearer when the player doesn't fit there. Each way climbs back along its line, up to FallDistance high,
     * until a block: it must fall at least MinFall + 1. Ways with ROOM around the player beat squeezed ones, then the
     * higher fall, then the steeper and nearer heading; the first of those with a point the player can see wins.
     */
    private Approach plan(LocalPlayer player, Entity entity) {
        AABB box = leadBox(entity);
        Vec3 center = box.getCenter();
        double toward = Math.atan2(player.getZ() - center.z, player.getX() - center.x);
        double rise = fallDistance.getDouble() + 0.5;
        double needed = minFall.getDouble() + 1.0;
        List<Approach> found = new ArrayList<>();
        List<Double> scores = new ArrayList<>();
        int order = 0;
        if (System.currentTimeMillis() > bannedUntil) bannedWays.clear();
        for (Vec3 way : approaches(toward)) {
            order++;
            if (banned(way)) continue;
            Approach candidate = evaluate(player, box, way, rise, needed);
            if (candidate == null) continue;
            found.add(candidate);
            scores.add(score(candidate.roomy(), candidate.length() * way.y, rise, order));
        }
        if (found.isEmpty()) return null;
        Integer[] ranked = new Integer[found.size()];
        for (int i = 0; i < ranked.length; i++) ranked[i] = i;
        java.util.Arrays.sort(ranked, (a, b) -> Double.compare(scores.get(b), scores.get(a)));
        for (Integer index : ranked) {
            if (entry(player, found.get(index)) != null) return found.get(index);
        }
        return found.get(ranked[0]);
    }

    /** The target's box PredictTicks ahead. */
    private AABB leadBox(Entity entity) {
        double ticks = predictTicks.getDouble();
        return entity.getBoundingBox().move((entity.getX() - entity.xo) * ticks, (entity.getY() - entity.yo) * ticks, (entity.getZ() - entity.zo) * ticks);
    }

    /**
     * One heading's way in: the farthest strike spot the player fits in (HitRange - 0.3 out, a block nearer at a
     * time), then the climb back along it up to {@code rise} high, with ROOM when there is room; null if it falls
     * less than {@code needed}.
     */
    private Approach evaluate(LocalPlayer player, AABB box, Vec3 way, double rise, double needed) {
        Vec3 center = box.getCenter();
        for (double reach = hitRange.getDouble() - 0.3; reach >= 1.0; reach -= 1.0) {
            Vec3 eye = spot(center, box, way, reach);
            Vec3 feet = eye.subtract(0.0, player.getEyeHeight(), 0.0);
            if (!fits(player, feet, TIGHT)) continue;
            double max = rise / way.y;
            boolean roomy = fits(player, feet, ROOM);
            double length = clearLength(player, feet, way, max, roomy ? ROOM : TIGHT);
            if (roomy && length * way.y < needed) {
                roomy = false;
                length = clearLength(player, feet, way, max, TIGHT);
            }
            return length * way.y >= needed ? new Approach(feet, way, length, eye, roomy) : null;
        }
        return null;
    }

    /**
     * The way already taken, moved with the target: kept unless it got banned, lost its room or its fall, or, while
     * climbing, has no point left the player can reach.
     */
    private Approach keep(LocalPlayer player, Entity entity, Approach taken) {
        if (banned(taken.way())) return null;
        Approach moved = evaluate(player, leadBox(entity), taken.way(), fallDistance.getDouble() + 0.5, minFall.getDouble() + 1.0);
        if (moved == null || taken.roomy() && !moved.roomy()) return null;
        return diving || entry(player, moved) != null ? moved : null;
    }

    /** Higher is better: room first, then the fall (in whole blocks, up to the climb), then the earlier way. */
    static double score(boolean roomy, double fall, double rise, int order) {
        return (roomy ? 1_000_000.0 : 0.0) + Math.floor(Math.min(fall, rise)) * 1000.0 - order;
    }

    /** How far past HitRange the elytra pulses stop on a way rising {@code rise} per block: the flatter, the later. */
    static double closeMargin(double rise) {
        return Math.max(1.0, CLOSE_MARGIN * rise * rise);
    }

    /** The first point out from {@code center} along {@code way} whose distance to {@code box} reaches {@code reach}. */
    static Vec3 spot(Vec3 center, AABB box, Vec3 way, double reach) {
        double limit = reach + box.getXsize() + box.getYsize() + box.getZsize();
        for (double t = 0.0; t <= limit; t += 0.1) {
            Vec3 eye = center.add(way.scale(t));
            if (MaceUtil.reach(eye, box) >= reach) return eye;
        }
        return center.add(way.scale(limit));
    }

    /** The highest point of the way's line the player's feet can see, or null. */
    private static Vec3 entry(LocalPlayer player, Approach way) {
        Vec3 feet = player.position();
        for (double t = way.length(); t >= 0.0; t -= 1.0) {
            Vec3 point = way.feet().add(way.way().scale(t));
            if (clear(player, feet, point) && passes(player, feet, point)) return point;
        }
        return null;
    }

    /** The player's whole box gets from {@code from} to {@code to} in a straight line, not just a ray from the feet. */
    private static boolean passes(LocalPlayer player, Vec3 from, Vec3 to) {
        Vec3 step = to.subtract(from);
        double length = step.length();
        if (length < 1.0E-3) return true;
        step = step.scale(0.5 / length);
        Vec3 at = from;
        for (double t = 0.5; t < length; t += 0.5) {
            at = at.add(step);
            if (!fits(player, at, TIGHT)) return false;
        }
        return fits(player, to, TIGHT);
    }

    /**
     * Climbing for {@code STUCK_TICKS} without getting a block away from where it started, short of the way's top
     * and not eating: the way in is boxed in from here, so it is dropped for {@code BAN_MS} and another one is planned.
     */
    private void unstick(LocalPlayer player) {
        Vec3 here = player.position();
        boolean waiting = eatHold || approach != null && here.distanceTo(approach.top()) < 2.0;
        if (diving || waiting || stuckAt == null || here.distanceTo(stuckAt) > 1.0) {
            stuckAt = here;
            stuckSince = player.tickCount;
            return;
        }
        if (player.tickCount - stuckSince < STUCK_TICKS) return;
        if (approach != null) {
            bannedWays.add(approach.way());
            bannedUntil = System.currentTimeMillis() + BAN_MS;
        }
        approachFor = Integer.MIN_VALUE;
        stuckAt = here;
        stuckSince = player.tickCount;
    }

    private boolean banned(Vec3 way) {
        for (Vec3 other : bannedWays) {
            if (other.dot(way) > 0.999) return true;
        }
        return false;
    }

    private static boolean fits(LocalPlayer player, Vec3 feet, double room) {
        return MC.level.noCollision(player, player.getBoundingBox().move(feet.subtract(player.position())).inflate(room));
    }

    /** How far from {@code from} along {@code way} the player fits with {@code room}, block by block, up to {@code max}. */
    private static double clearLength(LocalPlayer player, Vec3 from, Vec3 way, double max, double room) {
        for (double t = 1.0; t <= max; t += 1.0) {
            if (!fits(player, from.add(way.scale(t)), room)) return t - 1.0;
        }
        return max;
    }

    /** The target's eyes a few ticks ahead, moved behind its shield when it holds one. */
    private Vec3 lead(Entity entity) {
        double ticks = predictTicks.getDouble();
        Vec3 eye = entity.getEyePosition().add((entity.getX() - entity.xo) * ticks, (entity.getY() - entity.yo) * ticks, (entity.getZ() - entity.zo) * ticks);
        return MaceUtil.holdingShield(entity) ? eye.add(behind(entity.getYRot())) : eye;
    }

    /** {@code SHIELD_OFFSET} blocks behind something facing {@code yaw}, flat. */
    static Vec3 behind(float yaw) {
        double rad = Math.toRadians(yaw);
        return new Vec3(Math.sin(rad) * SHIELD_OFFSET, 0.0, -Math.cos(rad) * SHIELD_OFFSET);
    }

    /** {@code point} if the player's feet see it, else the first of the eight around it half a block up; null if none. */
    private static Vec3 visibleSpot(LocalPlayer player, Vec3 point, Vec3 feet) {
        if (clear(player, point, feet)) return point;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Vec3 spot = point.add(dx, 0.5, dz);
                if (clear(player, spot, feet)) return spot;
            }
        }
        return null;
    }

    private static boolean clear(LocalPlayer player, Vec3 from, Vec3 to) {
        return MC.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.BLOCK;
    }

    /**
     * Puts the client where the server already is before the smash. FakeFly takes the elytra off the chest, so the
     * server stops the glide, but the client keeps its glide flag until told otherwise and pins fallDistance to 1
     * whenever it sinks slower than half a block a tick: both make canSmashAttack false and the hit lands weak.
     */
    private boolean smashReady(LocalPlayer player) {
        if (player.isFallFlying()) player.stopFallFlying();
        if (player.fallDistance < descent) player.fallDistance = descent;
        return MaceItem.canSmashAttack(player);
    }

    // ---- The elytra worn on the chest ----

    /**
     * With an elytra on, the server glides and pins fallDistance near 1, so no smash lands. As the dive closes in the
     * chestplate goes on (FakeFly then holds its pulses, as with a chestplate worn), and once the dive is over the
     * elytra goes back on so the climb glides again.
     */
    private void swapChest(LocalPlayer player) {
        if (!chestSwap.get()) return;
        if (closing && wearsElytra(player) && !woreChestplate) {
            int slot = ChestSwap.bestChestplate(player);
            if (slot >= 0 && InventoryActions.swapMenu(player, InventoryActions.menuSlot(slot), CHEST_MENU, AntiCheat.grimInventory())) {
                woreChestplate = true;
            }
        } else if (!closing && woreChestplate) {
            restoreElytra(player);
        }
    }

    /** Wearing the elytra with a chestplate to swap to: the smash would land weak, so it waits for the swap. */
    private boolean waitsForChestplate(LocalPlayer player) {
        return chestSwap.get() && wearsElytra(player) && ChestSwap.bestChestplate(player) >= 0;
    }

    private void restoreElytra(LocalPlayer player) {
        if (wearsElytra(player)) {
            woreChestplate = false;
            return;
        }
        int slot = ChestSwap.bestElytra(player);
        if (slot < 0) {
            woreChestplate = false;
            return;
        }
        if (InventoryActions.swapMenu(player, InventoryActions.menuSlot(slot), CHEST_MENU, AntiCheat.grimInventory())) woreChestplate = false;
    }

    private static boolean wearsElytra(LocalPlayer player) {
        return player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
    }

    private void idle() {
        if (woreChestplate && MC.player != null && MC.gameMode != null) restoreElytra(MC.player);
        steering = false;
        diving = false;
        closing = false;
        eatHold = false;
        if (holdingForward) {
            KeyMapping.setAll();
            holdingForward = false;
        }
    }

    private void trackDescent(LocalPlayer player) {
        double y = player.getY();
        if (player.onGround() || player.isInWater() || player.onClimbable() || Double.isNaN(lastY)) descent = 0.0;
        else if (y < lastY) descent += lastY - y;
        else if (y > lastY + 0.05) descent = 0.0;
        lastY = y;
    }

    // ---- The targets ----

    private static boolean naked(Entity entity) {
        return entity instanceof Player other && other.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && other.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                && other.getItemBySlot(EquipmentSlot.LEGS).isEmpty() && other.getItemBySlot(EquipmentSlot.FEET).isEmpty();
    }

    /** The players the mace goes for: alive, not you, not a friend, not a spectator. */
    public static boolean valid(LocalPlayer player, Entity entity) {
        return entity != player && entity.isAlive() && !entity.isRemoved() && entity instanceof Player other && !other.isSpectator()
                && !Manager.FRIEND.contains(other.getGameProfile().name());
    }

    private boolean followable(LocalPlayer player, Entity entity) {
        if (entity == player || entity == MC.getCameraEntity() || !(entity instanceof Player other)) return false;
        if (!other.isAlive() || other.isRemoved() || other.isSpectator() || other.isCreative()) return false;
        if (player.getEyePosition().distanceTo(other.position()) > range.getDouble()) return false;
        if (ignoreNakeds.get() && naked(other)) return false;
        return friends.get() || !Manager.FRIEND.contains(other.getGameProfile().name());
    }

    private static double angleTo(LocalPlayer player, Entity entity) {
        Vec3 to = entity.getBoundingBox().getCenter().subtract(player.getEyePosition()).normalize();
        return Math.toDegrees(Math.acos(Mth.clamp(player.getViewVector(1f).dot(to), -1.0, 1.0)));
    }

    private double score(LocalPlayer player, Entity entity) {
        return switch (sorting.get()) {
            case Crosshair -> angleTo(player, entity);
            case Health -> entity instanceof LivingEntity living ? living.getHealth() + living.getAbsorptionAmount() : 100.0;
            case Distance -> player.getEyePosition().distanceTo(entity.position());
        };
    }

    private List<Entity> targets(LocalPlayer player) {
        List<Entity> list = new ArrayList<>();
        for (Entity entity : MC.level.entitiesForRendering()) {
            if (followable(player, entity)) list.add(entity);
        }
        list.sort(Comparator.comparingDouble(entity -> score(player, entity)));
        return list;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        Entity entity = target;
        if (!render.get() || entity == null || MC.player == null || !steering) return;
        float delta = event.getDelta();
        AABB box = entity.getBoundingBox().move(Mth.lerp(delta, entity.xOld, entity.getX()) - entity.getX(),
                Mth.lerp(delta, entity.yOld, entity.getY()) - entity.getY(), Mth.lerp(delta, entity.zOld, entity.getZ()) - entity.getZ());
        try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
            lines.box(box, color.get().getRGB(), 1.5f);
        }
    }

    @Override
    public String getInfo() {
        if (MC.player == null || target == null || !steering) return null;
        return String.format(Locale.ROOT, "%s %d", diving ? "Dive" : "Climb", strikes);
    }
}
