package vanita.client.impl.util.combat;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import vanita.client.impl.util.player.AuraMath;
import vanita.client.impl.util.player.RotationMath;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/** Where a crystal fits, how to click it, and what the eye reaches, for the AutoCrystal. Client thread. */
public final class CrystalSpots {
    /** The body heights, as a share of the box, that canSee checks for a clear line. */
    private static final double[] SIGHT_HEIGHTS = {0.0, 0.5, 1.0};
    /** Mio's click points on a base: near each corner across, near the bottom, the top and just under the top. */
    private static final double[] CLICK_ACROSS = {0.05, 0.95};
    private static final double[] CLICK_HEIGHTS = {0.05, 0.95, 0.99};
    /**
     * A crystal breaks blocks with less explosion resistance than this: its strongest ray starts at 7.8 (6 x 1.3) and
     * a block costs (resistance + 0.3) x 0.3.
     */
    public static final float EXPLOSION_BREAKS = 25.7f;

    /** A crystal's explosion breaks this block: vanilla's resistance is the larger of the block's and its fluid's. */
    public static boolean blownUp(BlockGetter level, BlockPos pos, BlockState state) {
        return !state.isAir()
                && Math.max(state.getBlock().getExplosionResistance(), level.getFluidState(pos).getExplosionResistance()) < EXPLOSION_BREAKS;
    }

    /** AntiKick: a drop this close to the eye can land in attack range. */
    public static final int DROP_REACH = 7;
    /** A crystal's rays die out by about 10.4 blocks. */
    public static final double EXPLOSION_REACH = 10.5;

    /** The click on a base: the hit sent, and the aim that faces it. */
    public record Placement(BlockHitResult hit, float[] aim) {}

    private CrystalSpots() {}

    /**
     * Obsidian or bedrock within {@code range} of the eye (to the closest point of the block) whose crystal fits: air
     * above, inside the build height, and nothing in the crystal's room but spectators and {@code gone} entities
     * (EndCrystalItem.useOn's checks).
     */
    public static List<BlockPos> bases(LocalPlayer player, BlockGetter world, double range, Predicate<Entity> gone) {
        Vec3 eye = player.getEyePosition();
        Level level = player.level();
        int reach = (int) Math.ceil(range);
        BlockPos origin = BlockPos.containing(eye);
        List<BlockPos> bases = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-reach, -reach, -reach), origin.offset(reach, reach, reach))) {
            if (distance(eye, new AABB(pos)) > range) continue;
            BlockState state = world.getBlockState(pos);
            if (!state.is(Blocks.OBSIDIAN) && !state.is(Blocks.BEDROCK)) continue;
            BlockPos above = pos.above();
            if (!level.isInsideBuildHeight(above.getY()) || !world.getBlockState(above).isAir()) continue;
            if (!level.getEntities((Entity) null, room(pos), e -> !e.isSpectator() && !gone.test(e)).isEmpty()) continue;
            bases.add(pos.immutable());
        }
        return bases;
    }

    /**
     * Mio's scan of the bases around you: each axis from -floor(range) up to, not including, ceil(range), off your feet
     * across and your eye up, x then y then z, keeping those whose centre is within {@code range} of the eye. The order
     * settles ties, so it is part of the pick.
     */
    public static List<BlockPos> scan(Vec3 feet, Vec3 eye, double range) {
        List<BlockPos> spots = new ArrayList<>();
        int low = (int) -Math.floor(range);
        int high = (int) Math.ceil(range);
        for (int x = low; x < high; x++) {
            for (int y = low; y < high; y++) {
                for (int z = low; z < high; z++) {
                    BlockPos pos = BlockPos.containing(feet.x + x, eye.y + y, feet.z + z);
                    if (eye.distanceTo(Vec3.atCenterOf(pos)) <= range) spots.add(pos);
                }
            }
        }
        return spots;
    }

    /**
     * Mio's check that a crystal goes on {@code pos}: obsidian or bedrock, air or fire above (the fire is put out first),
     * and nothing in the crystal's room or where {@code ahead} says a player will be. A crystal within {@code crystalReach}
     * of the eye does not count: it gets hit, so the best spot stays the best spot.
     */
    public static boolean fits(LocalPlayer player, BlockGetter world, BlockPos pos, double crystalReach, List<AABB> ahead) {
        BlockState state = world.getBlockState(pos);
        if (!state.is(Blocks.OBSIDIAN) && !state.is(Blocks.BEDROCK)) return false;
        Level level = player.level();
        BlockPos above = pos.above();
        if (!level.isInsideBuildHeight(above.getY())) return false;
        BlockState over = world.getBlockState(above);
        if (!over.isAir() && !over.is(Blocks.FIRE)) return false;
        AABB room = room(pos);
        for (AABB box : ahead) {
            if (box.intersects(room)) return false;
        }
        Vec3 eye = player.getEyePosition();
        double reachSqr = crystalReach * crystalReach;
        return level.getEntities((Entity) null, room, e -> e.isAlive() && !e.isSpectator()
                && !(e instanceof EndCrystal && eye.distanceToSqr(e.position()) <= reachSqr)).isEmpty();
    }

    /**
     * How to click {@code base}, as Mio does: of 12 points near the base's corners, the closest one the eye's ray
     * reaches the base at, on the face it enters (vanilla puts the crystal on top whatever face is clicked, and an
     * anticheat refuses a face the eye cannot see, such as the top of a base above the eye).
     * <p>
     * Grim: within vanilla block reach, and the aim's ray from the eye must hit the base there; the hit is that ray's.
     * Otherwise: within the server's reach + 1, the face centre of the closest seen point; with none seen, only with its
     * centre up to {@code wallRange}, on the first side turned to the eye with no full block over it. Null when the base
     * cannot be clicked.
     */
    public static Placement placement(LocalPlayer player, BlockGetter world, BlockPos base, boolean grim, double wallRange) {
        Vec3 eye = player.getEyePosition();
        if (!player.isWithinBlockInteractionRange(base, grim ? 0.0 : 1.0)) return null;
        List<Vec3> points = new ArrayList<>(12);
        for (double x : CLICK_ACROSS) {
            for (double y : CLICK_HEIGHTS) {
                for (double z : CLICK_ACROSS) points.add(new Vec3(base.getX() + x, base.getY() + y, base.getZ() + z));
            }
        }
        Placement best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Vec3 point : points) {
            BlockHitResult seen = world.clip(new ClipContext(eye, point, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            if (seen.getType() != HitResult.Type.BLOCK || !seen.getBlockPos().equals(base)) continue;
            double distance = seen.getLocation().distanceTo(eye);
            if (distance >= bestDistance) continue;
            float[] aim = RotationMath.rotation(eye.x, eye.y, eye.z, point.x, point.y, point.z);
            BlockHitResult hit = grim ? hitAlong(player, world, base, aim) : faceCentre(base, seen.getDirection());
            if (hit == null) continue;
            best = new Placement(hit, aim);
            bestDistance = distance;
        }
        if (best != null || grim) return best;
        if (eye.distanceTo(Vec3.atCenterOf(base)) > wallRange) return null;
        Direction side = firstSide(eye, base, world);
        if (side == null) return null;
        BlockHitResult hit = faceCentre(base, side);
        Vec3 at = hit.getLocation();
        return new Placement(hit, RotationMath.rotation(eye.x, eye.y, eye.z, at.x, at.y, at.z));
    }

    /** The click on the centre of {@code base}'s {@code side}. */
    private static BlockHitResult faceCentre(BlockPos base, Direction side) {
        Vec3 at = Vec3.atCenterOf(base).relative(side, 0.5);
        return new BlockHitResult(at, side, base, false);
    }

    /**
     * Mio's interactable side, for a click through blocks: the first of {@link #facingSides} with no full block over it
     * (null when every one is covered: StrictDirection skips such a base).
     */
    private static Direction firstSide(Vec3 eye, BlockPos base, BlockGetter world) {
        for (Direction side : facingSides(eye, base)) {
            BlockPos next = base.relative(side);
            BlockState state = world.getBlockState(next);
            if (state.canBeReplaced() || !state.isCollisionShapeFullBlock(world, next)) return side;
        }
        return null;
    }

    /**
     * The sides of {@code base} turned to the eye, in Direction order (Mio's, Grim strict): a side's plane lies between
     * the eye and the block's centre more than half a block out; the top only with the eye above the block, the bottom
     * only with the eye below it.
     */
    public static List<Direction> facingSides(Vec3 eye, BlockPos base) {
        double dx = eye.x - (base.getX() + 0.5);
        double dz = eye.z - (base.getZ() + 0.5);
        List<Direction> sides = new ArrayList<>(6);
        for (Direction side : Direction.values()) {
            boolean faces = switch (side) {
                case DOWN -> eye.y <= base.getY();
                case UP -> eye.y >= base.getY() + 1;
                case WEST -> dx < -0.5;
                case EAST -> dx > 0.5;
                case NORTH -> dz < -0.5;
                case SOUTH -> dz > 0.5;
            };
            if (faces) sides.add(side);
        }
        return sides;
    }

    /** The block the aim's ray hits within block reach (vanilla's pick), when it is {@code base}; else null. */
    public static BlockHitResult hitAlong(LocalPlayer player, BlockGetter world, BlockPos base, float[] aim) {
        return hitAlong(player.getEyePosition(), aim, player.blockInteractionRange(), world, base, player);
    }

    /** The block the aim's ray from {@code eye} hits within {@code range}, when it is {@code base}; else null. */
    public static BlockHitResult hitAlong(Vec3 eye, float[] aim, double range, BlockGetter world, BlockPos base, Entity viewer) {
        Vec3 end = eye.add(Vec3.directionFromRotation(aim[1], aim[0]).scale(range));
        BlockHitResult hit = world.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, viewer));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(base) ? hit : null;
    }

    /** The room a crystal on {@code base} needs free of entities: the two blocks above it (EndCrystalItem.useOn). */
    public static AABB room(BlockPos base) {
        return new AABB(base.getX(), base.getY() + 1, base.getZ(), base.getX() + 1, base.getY() + 3, base.getZ() + 1);
    }

    /** Where a crystal on {@code base} spawns, and so where it explodes. */
    public static Vec3 crystalCenter(BlockPos base) {
        return new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
    }

    /** The box of a crystal on {@code base}: 2 wide, 2 high. */
    public static AABB crystalBox(BlockPos base) {
        return new AABB(base.getX() - 0.5, base.getY() + 1.0, base.getZ() - 0.5, base.getX() + 1.5, base.getY() + 3.0, base.getZ() + 1.5);
    }

    /** A clear collider line from the eye to the centre or a corner of the box, at its bottom, middle or top. */
    public static boolean canSee(Vec3 eye, AABB box, BlockGetter world, Entity viewer) {
        double cx = (box.minX + box.maxX) / 2.0;
        double cz = (box.minZ + box.maxZ) / 2.0;
        double[][] columns = {{cx, cz}, {box.minX, box.minZ}, {box.maxX, box.minZ}, {box.minX, box.maxZ}, {box.maxX, box.maxZ}};
        for (double share : SIGHT_HEIGHTS) {
            double y = box.minY + (box.maxY - box.minY) * share;
            for (double[] column : columns) {
                ClipContext ray = new ClipContext(eye, new Vec3(column[0], y, column[1]), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer);
                if (world.clip(ray).getType() == HitResult.Type.MISS) return true;
            }
        }
        return false;
    }

    /**
     * The aim's ray from the eye enters {@code box} within {@code reach} with no block before it (vanilla's pick, which
     * Grim checks). The eye inside the box always hits.
     */
    public static boolean rayHits(Vec3 eye, float[] aim, AABB box, double reach, BlockGetter world, Entity viewer) {
        if (box.contains(eye)) return true;
        Vec3 end = eye.add(Vec3.directionFromRotation(aim[1], aim[0]).scale(reach));
        Optional<Vec3> entry = box.clip(eye, end);
        if (entry.isEmpty()) return false;
        ClipContext ray = new ClipContext(eye, entry.get(), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, viewer);
        return world.clip(ray).getType() == HitResult.Type.MISS;
    }

    /**
     * A crystal exploding at {@code center} can break a block within DROP_REACH of the eye: its drops would take the
     * next entity IDs right beside you, where a predicted hit on one kicks.
     */
    public static boolean breaksBlocksNear(Vec3 eye, Vec3 center, Level level) {
        BlockPos origin = BlockPos.containing(eye);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-DROP_REACH, -DROP_REACH, -DROP_REACH), origin.offset(DROP_REACH, DROP_REACH, DROP_REACH))) {
            Vec3 middle = Vec3.atCenterOf(pos);
            if (middle.distanceToSqr(eye) > DROP_REACH * DROP_REACH) continue;
            if (middle.distanceToSqr(center) > EXPLOSION_REACH * EXPLOSION_REACH) continue;
            BlockState state = level.getBlockState(pos);
            if (!blownUp(level, pos, state)) continue;
            if (exposed(center, pos, level)) return true;
        }
        return false;
    }

    /** From the eye to the closest point of the box; 0 inside it. */
    public static double distance(Vec3 eye, AABB box) {
        return AuraMath.boxDistance(eye.x, eye.y, eye.z, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
    }

    /** The explosion's rays can reach the block: the first block on the line from the centre is the block itself. */
    private static boolean exposed(Vec3 center, BlockPos pos, Level level) {
        ClipContext ray = new ClipContext(center, Vec3.atCenterOf(pos), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
        BlockHitResult hit = level.clip(ray);
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }
}
