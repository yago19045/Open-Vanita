package vanita.client.impl.grim.mine;

import net.minecraft.core.BlockPos;

/** One block being mined: the primary, or the server's delayed destroy (Hachimi's second, speed 1). */
final class GrimMine {
    final BlockPos pos;
    final int priority;
    final float speed;
    final boolean manual;
    float prev;
    float progress;
    float lastStep;
    boolean broken;
    boolean started;
    /** The START went out while the block was air (MineAir). */
    boolean air;
    int ticks;
    int attempts;
    int tool = -1;
    /** The sequence of the last STOP that should break it, -1 for none: no other STOP until the server answers it. */
    int stopSeq = -1;
    /** Ticks waited for that answer. */
    int waited;

    GrimMine(BlockPos pos, int priority, float speed, boolean manual) {
        this.pos = pos;
        this.priority = priority;
        this.speed = speed;
        this.manual = manual;
    }

    /** Back to before the START: the next step starts again. */
    void reset() {
        prev = 0f;
        progress = 0f;
        lastStep = 0f;
        broken = false;
        started = false;
        air = false;
        ticks = 0;
        attempts = 0;
        stopSeq = -1;
        waited = 0;
    }
}
