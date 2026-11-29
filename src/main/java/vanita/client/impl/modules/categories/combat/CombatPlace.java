package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.world.Holes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Disa's CombatPlace: obsidian where the enemy is walking to, at their feet and face a few ticks ahead, so they run
 * into it; with Flatten under them too, which also gives the rest something to stand on.
 */
@AutoService(Module.class)
public class CombatPlace extends PlaceModule {
    public enum Priority {Closest, Health}

    /** Vanilla gravity and air drag per tick. */
    static final double GRAVITY = 0.08;
    static final double DRAG = 0.98;
    /** How high a player steps up without jumping. */
    static final double STEP = 0.6;
    /** Slower than this per tick counts as standing still. */
    private static final double STILL = 1.0E-3;
    /** Targets this much further than Range are still followed: they may walk into it. */
    private static final double TARGET_EXTRA = 4.0;
    private static final int SUPPORT_DEPTH = 2;

    public final NumberSetting range = num("Range", "How far from your eyes a block may go", 1.0, 6.0, 5.0, 0.5, null, null).withSuffix("m");
    public final EnumSetting<Priority> priority = enm("Priority", "Which enemy: the closest or the one with the least health", Priority.Closest);
    public final BooleanSetting flatten = bool("Flatten", "The block under the target", true);
    public final BooleanSetting predict = bool("Predict", "Places where the target is going", true);
    public final NumberSetting predictTicks = num("PredictTicks", "Ticks ahead", 1, 20, 2, 1, null, null).in(predict);
    public final BooleanSetting realY = bool("RealY", "The prediction falls and steps like the target would", true).in(predict);
    public final BooleanSetting noHoles = bool("NoHoles", "Leaves alone a target sitting in a hole", false);
    public final BooleanSetting face = bool("Face", "The block at their face", true);
    public final BooleanSetting antiStep = bool("AntiStep", "One more block over the face, so they cannot step over", false);
    public final BooleanSetting sideBlocks = bool("SideBlocks", "The same beside each predicted spot", false);
    public final BooleanSetting strict = bool("Strict", "Never on a mob, nor on a crystal unless Attack is on", true);
    public final BooleanSetting safety = bool("Safety", "Never where you stand", true);
    public final BooleanSetting selfPredict = bool("SelfPredict", "Never where you are about to walk", true);
    public final NumberSetting selfPredictTicks = num("SelfPredictTicks", "Ticks ahead", 1, 20, 3, 1, null, null).in(selfPredict);

    public CombatPlace() {
        super("CombatPlace", "Places obsidian in the way of your enemies", Category.COMBAT, false);
        hide(autoDisable, jump, chorus, pearl, rubberBand);
        ownSettingsFirst();
    }

    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        Level level = player.level();
        Player target = target(player);
        if (target == null) return Collections.emptyList();
        Set<BlockPos> spots = new LinkedHashSet<>();
        BlockPos under = target.blockPosition().below();
        if (on(flatten)) spots.add(under);

        List<AABB> path = path(target, on(predict) ? predictTicks.getInt() : 1, on(predict) && on(realY));
        boolean still = Math.hypot(target.getX() - target.xo, target.getZ() - target.zo) < STILL
                && Math.hypot(target.getDeltaMovement().x, target.getDeltaMovement().z) < STILL;
        boolean stays = Holes.inHole(level, target) && staysAt(target.blockPosition(), path);
        if (!(on(noHoles) && stays) && !still) {
            for (AABB box : path) {
                BlockPos feet = feet(box);
                if (!level.getBlockState(feet).canBeReplaced() || !level.getBlockState(feet.above()).canBeReplaced()) break;
                column(level, feet, spots);
                if (on(sideBlocks)) {
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        BlockPos beside = feet.relative(side);
                        if (level.getBlockState(beside).canBeReplaced()) column(level, beside, spots);
                    }
                }
            }
        }

        List<AABB> self = on(selfPredict) ? path(player, selfPredictTicks.getInt(), true) : List.of();
        Vec3 eye = player.getEyePosition();
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos pos : spots) {
            if (eye.distanceTo(Vec3.atCenterOf(pos)) > range.getDouble()) continue;
            if (!valid(player, pos, self) || blockBetween(target, pos)) continue;
            out.add(pos);
        }
        out.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingDouble(pos -> eye.distanceToSqr(Vec3.atCenterOf(pos))));
        return out;
    }

    /** The blocks for one predicted spot: under it with Flatten, the feet unless the face alone will do, the face, AntiStep. */
    private void column(Level level, BlockPos feet, Set<BlockPos> spots) {
        BlockPos head = feet.above();
        if (on(flatten)) spots.add(feet.below());
        boolean faceHolds = on(face) && supported(level, head, Set.of(feet), SUPPORT_DEPTH);
        if (!faceHolds) spots.add(feet);
        if (on(face)) spots.add(head);
        if (on(antiStep)) spots.add(feet.above(2));
    }

    /** Something next to {@code pos} to click against, or a support for it at most {@code depth} blocks away. */
    private static boolean supported(Level level, BlockPos pos, Set<BlockPos> skip, int depth) {
        for (Direction dir : Direction.values()) {
            BlockPos next = pos.relative(dir);
            if (!skip.contains(next) && !level.getBlockState(next).canBeReplaced()) return true;
        }
        if (depth <= 0) return false;
        Set<BlockPos> deeper = new HashSet<>(skip);
        deeper.add(pos);
        for (Direction dir : Direction.values()) {
            BlockPos next = pos.relative(dir);
            if (!deeper.contains(next) && supported(level, next, deeper, depth - 1)) return true;
        }
        return false;
    }

    /** Disa's isValidSpot: empty, in the world, nobody in it, and not where you are or are going. */
    private boolean valid(LocalPlayer player, BlockPos pos, List<AABB> self) {
        Level level = player.level();
        if (!level.getBlockState(pos).canBeReplaced() || !level.isInsideBuildHeight(pos.getY())) return false;
        AABB block = new AABB(pos);
        for (Player other : level.players()) {
            if (other.getBoundingBox().intersects(block)) return false;
        }
        if (on(strict)) {
            for (Entity entity : level.getEntities((Entity) null, block, entity -> entity.isAlive()
                    && (entity instanceof LivingEntity || entity instanceof EndCrystal))) {
                if (!(entity instanceof EndCrystal) || !on(attack)) return false;
            }
        }
        if (on(safety) && player.getBoundingBox().intersects(block)) return false;
        for (AABB box : self) {
            BlockPos feet = feet(box);
            if (box.intersects(block) || pos.equals(feet) || pos.equals(feet.above())) return false;
            if (on(antiStep) && pos.equals(feet.above(2))) return false;
        }
        return true;
    }

    /** The target cannot see the spot from its eyes nor its body: another block is in the way. */
    private static boolean blockBetween(Player target, BlockPos pos) {
        Vec3 to = Vec3.atCenterOf(pos);
        return blocked(target, target.getEyePosition(), to, pos) && blocked(target, target.getBoundingBox().getCenter(), to, pos);
    }

    private static boolean blocked(Player target, Vec3 from, Vec3 to, BlockPos pos) {
        BlockHitResult hit = target.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
        return hit.getType() == HitResult.Type.BLOCK && !hit.getBlockPos().equals(pos);
    }

    // ---- Targeting ----

    private Player target(LocalPlayer player) {
        Comparator<Player> order = priority.get() == Priority.Health
                ? Comparator.comparingDouble((Player other) -> other.getHealth() + other.getAbsorptionAmount())
                : Comparator.comparingDouble(other -> other.distanceToSqr(player));
        Player best = null;
        for (Player other : MC.level.players()) {
            if (!enemy(player, other) || player.distanceTo(other) > range.getDouble() + TARGET_EXTRA || !targetable(other)) continue;
            if (best == null || order.compare(other, best) < 0) best = other;
        }
        return best;
    }

    /** NoHoles leaves alone a target that stays in its hole, unless Flatten has something to place under it. */
    private boolean targetable(Player other) {
        Level level = other.level();
        if (!on(noHoles) || !Holes.inHole(level, other)) return true;
        if (!staysAt(other.blockPosition(), path(other, on(predict) ? predictTicks.getInt() : 1, on(predict) && on(realY)))) return true;
        return on(flatten) && level.getBlockState(other.blockPosition().below()).canBeReplaced();
    }

    private static boolean staysAt(BlockPos feet, List<AABB> path) {
        return path.isEmpty() || feet(path.get(path.size() - 1)).equals(feet);
    }

    // ---- Prediction ----

    static BlockPos feet(AABB box) {
        return BlockPos.containing((box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2);
    }

    /** Where {@code entity} will be over the next ticks, from how it moved last tick (or its velocity, when faster). */
    private static List<AABB> path(Entity entity, int ticks, boolean withY) {
        Vec3 moved = new Vec3(entity.getX() - entity.xo, entity.getY() - entity.yo, entity.getZ() - entity.zo);
        Vec3 velocity = entity.getDeltaMovement();
        Vec3 step = velocity.horizontalDistanceSqr() > moved.horizontalDistanceSqr() ? velocity : moved;
        Level level = entity.level();
        AABB box = entity.getBoundingBox();
        boolean ground = entity.onGround() || !level.noCollision(entity, box.move(0, -0.05, 0));
        return predict(test -> level.noCollision(entity, test), box, step.x, step.y, step.z, ground, ticks, withY);
    }

    /**
     * Disa's getPredictedBoxes: the box moved {@code ticks} times by the horizontal speed, with gravity and drag when
     * {@code withY} and off the ground, stopped by walls and stepping up slabs. {@code free}: the box fits there.
     */
    static List<AABB> predict(Predicate<AABB> free, AABB box, double vx, double vy, double vz, boolean ground, int ticks, boolean withY) {
        List<AABB> out = new ArrayList<>(Math.max(ticks, 0));
        if (!withY) vy = 0;
        else if (ground) vy = Math.max(vy, 0);
        for (int i = 0; i < ticks; i++) {
            if (withY) {
                if (!ground) vy = (vy - GRAVITY) * DRAG;
                if (vy != 0) {
                    AABB moved = box.move(0, vy, 0);
                    if (free.test(moved)) {
                        box = moved;
                        ground = false;
                    } else {
                        if (vy < 0) ground = true;
                        vy = 0;
                    }
                }
                if (ground && free.test(box.move(0, -0.05, 0))) ground = false;
            }
            AABB across = box.move(vx, 0, vz);
            if (free.test(across)) {
                box = across;
            } else if (withY && ground && free.test(box.move(0, STEP, 0)) && free.test(box.move(vx, STEP, vz))) {
                box = box.move(vx, STEP, vz);
                for (double down = STEP; down > 0; down -= 0.125) {
                    if (free.test(box.move(0, -down, 0))) {
                        box = box.move(0, -down, 0);
                        break;
                    }
                }
            } else if (free.test(box.move(vx, 0, 0))) {
                box = box.move(vx, 0, 0);
            } else if (free.test(box.move(0, 0, vz))) {
                box = box.move(0, 0, vz);
            }
            out.add(box);
        }
        return out;
    }
}
