package vanita.client.impl.modules.categories.player;

import net.minecraft.core.BlockPos;

/**
 * AutoMine's pick for one tick, as Mio's offer: every provider offers a primary (and Double's secondary) at a priority,
 * and a lower priority never replaces a higher one that already has a primary, unless it asks to cancel the mining.
 */
final class AutoMineCandidates {
    /** Self while low-profile or on its Face block: it beats your own mining and Double's wait. */
    static final int ESCAPE = 1500;

    int priority = -1;
    BlockPos primary;
    BlockPos secondary;
    boolean cancel;

    void reset() {
        priority = -1;
        primary = null;
        secondary = null;
        cancel = false;
    }

    /** @return true when the offer is taken. */
    boolean offer(int priority, BlockPos primary, BlockPos secondary, boolean cancel) {
        if (this.priority > priority && this.primary != null && !this.cancel) return false;
        this.priority = priority;
        this.primary = primary;
        this.secondary = secondary;
        this.cancel = cancel;
        return true;
    }

    /** Keeps the primary and priority, and adds Double's secondary (Mio's Terrain beside a full surround). */
    void secondary(BlockPos secondary) {
        if (primary == null) primary = secondary;
        else this.secondary = secondary;
    }

    /** Ticks between Double's secondary and the primary: the server must take the first START first. */
    static int doubleDelay(boolean movementSync) {
        return movementSync ? 2 : 1;
    }
}
