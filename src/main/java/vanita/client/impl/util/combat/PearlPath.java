package vanita.client.impl.util.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Where a thrown ender pearl goes: the vanilla projectile tick, run ahead of time. */
public final class PearlPath {
    private static final double GRAVITY = 0.03;
    private static final double AIR_DRAG = 0.99;
    private static final double WATER_DRAG = 0.8;
    /** Fine enough not to step over a block the pearl goes through. */
    private static final double STEP = 0.15;

    private PearlPath() {
    }

    /**
     * The blocks the pearl goes through in order, up to the first {@code solid} one, which it hits and which is left
     * out. The first {@code skipTicks} ticks of flight count for the hit but give no blocks: the pearl is past them
     * before anything could be placed there.
     */
    public static List<BlockPos> blocks(Vec3 start, Vec3 velocity, int skipTicks, int maxTicks,
                                        Predicate<BlockPos> solid, Predicate<BlockPos> water) {
        Set<BlockPos> out = new LinkedHashSet<>();
        Vec3 pos = start;
        Vec3 motion = velocity;
        for (int tick = 1; tick <= maxTicks; tick++) {
            double drag = water.test(BlockPos.containing(pos)) ? WATER_DRAG : AIR_DRAG;
            motion = new Vec3(motion.x, motion.y - GRAVITY, motion.z).scale(drag);
            Vec3 next = pos.add(motion);
            int steps = Math.max(1, (int) Math.ceil(motion.length() / STEP));
            for (int step = 1; step <= steps; step++) {
                BlockPos block = BlockPos.containing(pos.lerp(next, step / (double) steps));
                if (solid.test(block)) return new ArrayList<>(out);
                if (tick > skipTicks) out.add(block);
            }
            pos = next;
        }
        return new ArrayList<>(out);
    }
}
