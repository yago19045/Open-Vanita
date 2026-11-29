package vanita.client.impl.util.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Where a surround goes: the blocks a box stands in, and the ring of blocks around them. Pure geometry. */
public final class SurroundMath {

    /** A box touching a block by less than this is not in it, so standing flush against a wall stays one block. */
    private static final double EDGE = 1.0E-3;
    /** Moving this far from the height you stood on changes it; a carpet or a snow layer does not. */
    private static final double HEIGHT_CHANGE = 0.4;

    private SurroundMath() {}

    /**
     * The blocks {@code box} stands in, at its feet: every column it covers, at its bottom rounded to the nearest block,
     * so standing on a slab or a chest counts the block above it.
     */
    public static Set<BlockPos> feet(AABB box) {
        int y = (int) Math.round(box.minY);
        int minX = (int) Math.floor(box.minX + EDGE);
        int maxX = (int) Math.floor(box.maxX - EDGE);
        int minZ = (int) Math.floor(box.minZ + EDGE);
        int maxZ = (int) Math.floor(box.maxZ - EDGE);
        Set<BlockPos> feet = new LinkedHashSet<>();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) feet.add(new BlockPos(x, y, z));
        }
        return feet;
    }

    /** The blocks next to {@code feet} on the four sides, not in it; with {@code floor}, the blocks under it first. */
    public static List<BlockPos> ring(Collection<BlockPos> feet, boolean floor) {
        Set<BlockPos> out = new LinkedHashSet<>();
        if (floor) {
            for (BlockPos pos : feet) out.add(pos.below());
        }
        for (BlockPos pos : feet) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = pos.relative(side);
                if (!feet.contains(next)) out.add(next);
            }
        }
        return new ArrayList<>(out);
    }

    /** Dropped below the height you stood on, or landed above it; a jump that comes back down does not count. */
    public static boolean heightChanged(double standingY, double y, boolean onGround) {
        if (y < standingY - HEIGHT_CHANGE) return true;
        return onGround && y > standingY + HEIGHT_CHANGE;
    }

    /** Whether you are over more than one block, and centring would bring the surround down to four. */
    public static boolean straddles(AABB box) {
        return feet(box).size() > 1;
    }

    /**
     * One tick of centring: towards {@code middle}, at most {@code maxStep} far (Mio moves no faster than walking, so
     * the anticheat sees a legal move); exactly the middle once it is that close.
     */
    public static Vec3 centreStep(Vec3 from, Vec3 middle, double maxStep) {
        Vec3 delta = middle.subtract(from);
        double distance = delta.length();
        if (distance <= maxStep) return middle;
        return from.add(delta.scale(maxStep / distance));
    }

    /** The blocks one above {@code ring}: SmartFace's face layer. */
    public static List<BlockPos> raised(Collection<BlockPos> ring) {
        List<BlockPos> out = new ArrayList<>(ring.size());
        for (BlockPos pos : ring) out.add(pos.above());
        return out;
    }

    /** The blocks right over your head, {@code height} blocks (your height, rounded up) above each feet block: Cover. */
    public static List<BlockPos> cover(Collection<BlockPos> feet, double height) {
        int up = (int) Math.ceil(height);
        List<BlockPos> out = new ArrayList<>(feet.size());
        for (BlockPos pos : feet) out.add(pos.above(up));
        return out;
    }

    /** The yaw that faces {@code to} from {@code from}, in Minecraft's degrees. */
    public static float yawTo(Vec3 from, Vec3 to) {
        return (float) Math.toDegrees(Math.atan2(to.z - from.z, to.x - from.x)) - 90f;
    }

    /** How far the look turns from {@code yaw} to face 0..180 degrees. */
    public static float yawDifference(float yaw, float target) {
        float diff = ((target - yaw) % 360f + 540f) % 360f - 180f;
        return Math.abs(diff);
    }

    /**
     * Mio's order: the smallest turn from {@code yaw} first, lower blocks first on a tie, so the rotations from one
     * block to the next stay short.
     */
    public static float yawCost(float yaw, Vec3 eye, BlockPos pos) {
        return yawDifference(yaw, yawTo(eye, Vec3.atCenterOf(pos))) + pos.getY() * 0.001f;
    }
}
