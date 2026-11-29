package vanita.client.impl.util.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** {@link HoleFinder} on the real world. Client thread. */
public final class Holes {
    /** Obsidian, crying obsidian, ender chests and anchors all resist at least this much. */
    private static final float BLAST_PROOF_RESISTANCE = 600f;

    private Holes() {}

    public static HoleFinder.Kind kind(BlockState state) {
        if (state.isAir()) return HoleFinder.Kind.AIR;
        if (state.is(Blocks.BEDROCK)) return HoleFinder.Kind.BEDROCK;
        if (state.getBlock().getExplosionResistance() >= BLAST_PROOF_RESISTANCE) return HoleFinder.Kind.BLAST_PROOF;
        return HoleFinder.Kind.OTHER;
    }

    /** The entity's feet stand in a 1x1 or 1x2 hole. */
    public static boolean inHole(BlockGetter level, Entity entity) {
        return holeAt(level, entity.blockPosition());
    }

    /** The cell at {@code feet} is part of a 1x1 or 1x2 hole. */
    public static boolean holeAt(BlockGetter level, BlockPos feet) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        HoleFinder.Surface surface = (x, y, z) -> kind(level.getBlockState(cursor.set(x, y, z)));
        int x = feet.getX();
        int y = feet.getY();
        int z = feet.getZ();
        // A double hole is reported from its minimum cell, which can be west or north of the feet.
        int[][] corners = {{x, z}, {x - 1, z}, {x, z - 1}};
        for (int[] corner : corners) {
            HoleFinder.Hole hole = HoleFinder.find(surface, corner[0], y, corner[1], true);
            if (hole != null && x >= hole.x() && x < hole.x() + hole.sizeX() && z >= hole.z() && z < hole.z() + hole.sizeZ()) {
                return true;
            }
        }
        return false;
    }
}
