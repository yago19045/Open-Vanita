package vanita.client.impl.modules.categories.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * PistonCrystal's geometry. A crystal is placed beside the spot it should explode in ({@code end}), on the side
 * {@code side}, and a piston behind it pushes it there: the piston faces {@code side.getOpposite()}, which it takes
 * when placed while looking towards {@code side}.
 */
public final class PistonCrystalMath {
    /** How far from a face boundary the sent aim stays, in degrees, so rounding never turns the piston. */
    static final float MARGIN = 5f;
    /** The highest pitch the fallback aim uses: well inside the horizontal looks. */
    static final float MAX_PITCH = 40f;

    private PistonCrystalMath() {
    }

    /** Where the crystal is placed to be pushed into {@code end}: the block beside it, on {@code side}. */
    public static BlockPos crystalSpot(BlockPos end, Direction side) {
        return end.relative(side);
    }

    /** The block the crystal on {@link #crystalSpot} stands on. */
    public static BlockPos base(BlockPos end, Direction side) {
        return end.below().relative(side);
    }

    /**
     * The spots a piston pushing the crystal from {@code side} into {@code end} can take: 1 to 3 blocks behind the end
     * spot along {@code side}, in line or one to either side, at the crystal's height or one above (the crystal is 2
     * wide and 2 high, so a head beside it still catches it). The in-line ones come first, the straight push from
     * right behind the crystal before all; the crystal's own spot is left out.
     */
    public static List<BlockPos> pistonSpots(BlockPos end, Direction side) {
        Direction across = side.getClockWise();
        List<BlockPos> spots = new ArrayList<>();
        for (int off : new int[]{0, -1, 1}) {
            for (int back = off == 0 ? 2 : 1; back <= 3; back++) {
                for (int up = 0; up <= 1; up++) spots.add(end.relative(side, back).relative(across, off).above(up));
            }
        }
        return spots;
    }

    /** Where a power source next to a piston facing {@code facing} may go: behind it first, never in front. */
    public static List<Direction> powerSides(Direction facing) {
        List<Direction> sides = new ArrayList<>();
        sides.add(facing.getOpposite());
        sides.add(Direction.UP);
        sides.add(facing.getClockWise());
        sides.add(facing.getCounterClockWise());
        sides.add(Direction.DOWN);
        return sides;
    }

    /** The yaw that looks straight towards a horizontal {@code side}. */
    public static float yaw(Direction side) {
        return switch (side) {
            case EAST -> -90f;
            case WEST -> 90f;
            case NORTH -> 180f;
            default -> 0f;
        };
    }

    /**
     * The direction a look points to most, as Direction.orderedByNearest picks it for a placed piston; null when
     * it is within {@code margin} degrees of another one.
     */
    public static Direction looking(float yaw, float pitch, float margin) {
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double horizontal = Math.cos(pitchRad);
        double x = -Math.sin(yawRad) * horizontal;
        double z = Math.cos(yawRad) * horizontal;
        double y = -Math.sin(pitchRad);
        double ax = Math.abs(x), ay = Math.abs(y), az = Math.abs(z);
        // Compared as angles from the boundary: tan(margin) on the larger component's share keeps a clear lead.
        double lead = Math.tan(Math.toRadians(margin));
        if (ay > ax && ay > az) {
            return ay - Math.max(ax, az) > lead * ay ? (y > 0 ? Direction.UP : Direction.DOWN) : null;
        }
        if (ax > az) {
            if (ax - Math.max(ay, az) <= lead * ax) return null;
            return x > 0 ? Direction.EAST : Direction.WEST;
        }
        if (az - Math.max(ax, ay) <= lead * az) return null;
        return z > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /**
     * The aim to send for placing the piston while aiming at {@code yaw}/{@code pitch}: that aim when it already looks
     * towards {@code side}, or else the yaw straight towards {@code side} (kept within 180 degrees of {@code yaw}) and
     * the pitch held under {@link #MAX_PITCH}.
     */
    public static float[] pistonAim(float yaw, float pitch, Direction side) {
        if (looking(yaw, pitch, MARGIN) == side) return new float[]{yaw, pitch};
        float straight = yaw + Mth.wrapDegrees(yaw(side) - yaw);
        return new float[]{straight, Mth.clamp(pitch, -MAX_PITCH, MAX_PITCH)};
    }
}
