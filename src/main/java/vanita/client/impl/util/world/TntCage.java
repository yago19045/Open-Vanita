package vanita.client.impl.util.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * TNTAura's shape around a target standing in {@code feet}: obsidian under them, on all four sides up to the height
 * of the TNT, and a roof over it; the TNT itself two blocks over their feet, against their head.
 */
public final class TntCage {
    /** How high over the feet the TNT goes. */
    public static final int TNT_LEVEL = 2;

    private TntCage() {}

    /** The obsidian, bottom up: floor, the sides level by level, then the roof. */
    public static List<BlockPos> cage(Collection<BlockPos> feet) {
        return cage(feet, true);
    }

    /** {@link #cage(Collection)}, the roof left out when {@code roof} is false. */
    public static List<BlockPos> cage(Collection<BlockPos> feet, boolean roof) {
        Set<BlockPos> out = new LinkedHashSet<>();
        List<BlockPos> ring = SurroundMath.ring(feet, true);
        for (BlockPos pos : ring) {
            // The floor comes first in the ring; the sides go up to the TNT's level.
            if (feet.contains(pos.above())) {
                out.add(pos);
                continue;
            }
            for (int level = 0; level <= TNT_LEVEL; level++) out.add(pos.above(level));
        }
        if (roof) {
            for (BlockPos pos : feet) out.add(pos.above(TNT_LEVEL + 1));
        }
        return new ArrayList<>(out);
    }

    /** Where the TNT goes over {@code foot}. */
    public static BlockPos tnt(BlockPos foot) {
        return foot.above(TNT_LEVEL);
    }

    /** The horizontal cage wall facing the player, left open until the TNT is lit. */
    public static Direction opening(Vec3 eye, BlockPos tnt) {
        double x = eye.x - (tnt.getX() + 0.5);
        double z = eye.z - (tnt.getZ() + 0.5);
        if (Math.abs(x) >= Math.abs(z)) return x >= 0.0 ? Direction.EAST : Direction.WEST;
        return z >= 0.0 ? Direction.SOUTH : Direction.NORTH;
    }
}
