package vanita.client.impl.util.world;

/**
 * One block's packet-mining state, as a pure state machine; Speedmine reads the world and sends the packets. The
 * block is opaque here (Speedmine passes the BlockState) and is only kept, never inspected.
 */
public final class MineAction {
    /** The shortest wait before a sent break that shows no result is mined again. */
    public static final long RESTART_MS = 200L;

    public enum Stage {
        /** Progress grows each tick. */
        MINING,
        /** Progress is at the threshold; the break goes out as soon as it can. */
        READY,
        /** The break is out; waiting for the block to go. */
        SENT,
        /** Broken; Instant watches for the block to come back. */
        INSTANT
    }

    /** What Speedmine does after a tick. */
    public enum Output {
        NONE,
        /** Send the break, then call {@link #sent} once it is out. */
        BREAK,
        /** Instant: the block is back, send the break again. The stage stays INSTANT. */
        REBREAK,
        /** The break never landed: start mining again. Progress is back to 0. */
        RESTART,
        /** Over: drop the action. */
        DONE,
        /** Over: abort it on the server, then drop it. */
        CANCEL
    }

    private Stage stage = Stage.MINING;
    private Object block;
    private float progress;
    private float prevProgress;
    private int attempts;
    /** Consecutive sent breaks that left the block in place after the confirmation window. */
    private int failedAttempts;
    /** INSTANT: ticks since the stage began or since the last rebreak. */
    private int stageTicks;
    /** INSTANT: ticks in a row without the block. */
    private int emptyTicks;
    private long sentAtMs;
    /** How long a sent break may show no result before it is mined again. */
    private long windowMs = RESTART_MS;

    public MineAction(Object block) {
        this.block = block;
    }

    /**
     * One client tick.
     *
     * @param block          the block at the position now; ignored while the position is gone
     * @param gone           the position is empty (air, or a replaceable block)
     * @param perTick        progress this tick with the tool the break will use
     * @param threshold      the progress the break waits for
     * @param instant        Instant is on
     * @param instantDelay   ticks after a break before a returned block is broken again
     * @param instantTimeout ticks in a row without the block before the watch ends
     */
    public Output tick(Object block, boolean gone, float perTick, float threshold, boolean instant,
                       int instantDelay, int instantTimeout, long nowMs) {
        prevProgress = progress;
        if (!gone) this.block = block;
        return switch (stage) {
            case MINING, READY -> grow(gone, perTick, threshold);
            case SENT -> awaitBreak(gone, instant, nowMs);
            case INSTANT -> watch(gone, instantDelay, instantTimeout);
        };
    }

    /** The break for this action went out; it has {@link #RESTART_MS} to show a result. */
    public void sent(long nowMs) {
        sent(nowMs, RESTART_MS);
    }

    /** The break for this action went out; it has {@code windowMs} (at least {@link #RESTART_MS}) to show a result. */
    public void sent(long nowMs, long windowMs) {
        stage = Stage.SENT;
        sentAtMs = nowMs;
        this.windowMs = Math.max(RESTART_MS, windowMs);
        attempts++;
    }

    /** Mines from zero again, unless the break already went out. @return true when the progress was cleared. */
    public boolean restart() {
        if (stage != Stage.MINING && stage != Stage.READY) return false;
        stage = Stage.MINING;
        progress = 0f;
        prevProgress = 0f;
        return true;
    }

    private Output grow(boolean gone, float perTick, float threshold) {
        if (gone) return Output.DONE;
        if (progress < threshold) progress += perTick;
        stage = progress >= threshold ? Stage.READY : Stage.MINING;
        return stage == Stage.READY ? Output.BREAK : Output.NONE;
    }

    private Output awaitBreak(boolean gone, boolean instant, long nowMs) {
        boolean late = nowMs - sentAtMs >= windowMs;
        if (gone) {
            if (instant) {
                failedAttempts = 0;
                stage = Stage.INSTANT;
                stageTicks = 0;
                emptyTicks = 0;
                return Output.NONE;
            }
            // Kept for the restart window, so a break the server rejects (the block comes back) is mined again.
            if (late) {
                failedAttempts = 0;
                return Output.DONE;
            }
            return Output.NONE;
        }
        if (!late) return Output.NONE;
        failedAttempts++;
        stage = Stage.MINING;
        progress = 0f;
        prevProgress = 0f;
        return Output.RESTART;
    }

    private Output watch(boolean gone, int instantDelay, int instantTimeout) {
        stageTicks++;
        if (gone) {
            if (instantTimeout <= 0) return Output.NONE;
            return ++emptyTicks >= instantTimeout ? Output.CANCEL : Output.NONE;
        }
        emptyTicks = 0;
        if (stageTicks < instantDelay) return Output.NONE;
        stageTicks = 0;
        return Output.REBREAK;
    }

    public Stage stage() {
        return stage;
    }

    public Object block() {
        return block;
    }

    public float progress() {
        return progress;
    }

    public float prevProgress() {
        return prevProgress;
    }

    /** Breaks sent so far. */
    public int attempts() {
        return attempts;
    }

    public int failedAttempts() {
        return failedAttempts;
    }
}
