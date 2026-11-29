package vanita.client.impl.modules.categories.player;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.function.Predicate;

/**
 * Instant rebreak: the block broken last. Once the rebreak delay passes with the block still standing there (the
 * server never broke it, or it was put back), Speedmine starts it over. The server turning it to air, or an entity
 * appearing in it (its drop), ends the watch. Client thread only.
 */
final class SpeedmineRebreakTracker {
    private final SpeedmineTimer timer;
    private boolean tracking;
    private BlockPos pos;

    SpeedmineRebreakTracker() {
        this(new SpeedmineTimer());
    }

    SpeedmineRebreakTracker(SpeedmineTimer timer) {
        this.timer = timer;
    }

    /** After a STOP: watches {@code pos} from now, unless a watch is on already. */
    void start(BlockPos pos) {
        if (tracking) return;
        tracking = true;
        this.pos = pos;
        timer.reset();
    }

    /** Ends the watch when the block is gone or not minable ({@code standing} false), or is no longer the target. */
    void validate(Predicate<BlockPos> standing, BlockPos miningPos) {
        if (!tracking || pos == null) return;
        if (!standing.test(pos)) reset();
        if (pos != null && !pos.equals(miningPos)) reset();
    }

    boolean delayElapsed(long delayMs) {
        return tracking && pos != null && timer.hasElapsed(delayMs);
    }

    boolean tracks(BlockPos pos) {
        return tracking && pos != null && pos.equals(this.pos);
    }

    /** The server set {@code pos} to air. */
    void onAir(BlockPos updated) {
        if (updated.equals(pos)) reset();
    }

    /** An entity appeared at {@code at}. */
    void onEntity(Vec3 at) {
        if (pos != null && new AABB(pos).contains(at)) reset();
    }

    void reset() {
        tracking = false;
        pos = null;
    }
}
