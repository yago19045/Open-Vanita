package vanita.client.impl.grim.mine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.function.Supplier;

/**
 * OpenHachimi's BlockPosBoxMultitask: one primary mine and the server's delayed destroy as a second. A START goes
 * out with a fake START after it and, with DoubleBreak, a STOP that is too early: the server keeps that block as a
 * delayed destroy which breaks by itself, the second. The primary sends its STOP at full progress; InstantMine keeps
 * it at full progress after the break so the next STOP on a replaced block breaks it at once. No START goes out
 * within COOLDOWN_MS of a STOP. A STOP that should break the block is not sent again until the server has answered
 * it (or ACK_WAIT_TICKS went by): each STOP restarts the cooldown, so repeating it while the block's update is still
 * on its way delayed every next block. A block the held tool breaks at once gets only the START, as in vanilla: with
 * no STOP the next block needs no cooldown. Client thread only.
 */
public final class GrimMineCore {
    /** Hachimi's NewDisabler: the wait after any STOP before the next START. */
    public static final long COOLDOWN_MS = 280L;
    /** The most ticks a STOP waits for the server's answer before it is sent again anyway. */
    public static final int ACK_WAIT_TICKS = 20;

    private final GrimMinePort port;
    private final Supplier<GrimMineConfig> config;
    private GrimMine primary;
    private GrimMine second;
    private boolean holding;
    private long lastStop = Long.MIN_VALUE / 2;

    public GrimMineCore(GrimMinePort port, Supplier<GrimMineConfig> config) {
        this.port = port;
        this.config = config;
    }

    /**
     * Makes {@code pos} the primary mine and sends its START when the cooldown allows. Refused for an unbreakable or
     * unselected block, and while a higher-priority primary is still mining a block in reach. The START only: the
     * progress is GrimTick's, which runs later in the same tick.
     */
    public boolean request(BlockPos pos, int priority, boolean manual) {
        if (port.unbreakable(pos) || !port.selected(pos)) return false;
        if (primary != null && primary.pos.equals(pos)) return true;
        GrimMineConfig c = config.get();
        // Hachimi: an automatic request on the block the server is already destroying leaves the primary alone.
        if (!manual && c.doubleBreak() && second != null && second.pos.equals(pos)) return true;
        if (primary != null && !primary.broken && primary.priority > priority && port.face(primary.pos) != null) return false;
        primary = new GrimMine(pos.immutable(), priority, c.speed(), manual);
        if (cooledDown()) start(primary, c);
        return true;
    }

    /** GrimTick: the hold first, then the primary's step, then the second. */
    public void tick() {
        GrimMineConfig c = config.get();
        if (holding && (second == null || second.broken)) drop();
        if (primary != null) step(primary, c);
        if (second != null) {
            second.prev = second.progress;
            progress(second, c);
            if (secondDone(second, c)) {
                second = null;
                if (holding) drop();
            }
        }
    }

    /** Forgets the primary; the server's delayed destroy goes on by itself. */
    public void cancel() {
        primary = null;
    }

    public void disable() {
        if (holding) drop();
        primary = null;
        second = null;
    }

    /** Any STOP sent, ours or another module's: the cooldown starts again. */
    public void stopSent() {
        lastStop = port.now();
    }

    private boolean cooledDown() {
        return port.now() - lastStop >= COOLDOWN_MS;
    }

    private void drop() {
        port.release();
        holding = false;
    }

    private void step(GrimMine m, GrimMineConfig c) {
        m.prev = m.progress;
        if (!m.started && cooledDown()) start(m, c);
        if (!m.started) return;
        progress(m, c);
        if (port.usingItem()) return;
        if (m.progress >= 1f && !port.unbreakable(m.pos) && !port.air(m.pos) && !port.held(m.pos)) finish(m, c);
    }

    private void start(GrimMine m, GrimMineConfig c) {
        if (port.unbreakable(m.pos)) return;
        Direction face = port.face(m.pos);
        if (face == null) return;
        if (port.air(m.pos)) {
            if (!c.mineAir()) return;
            m.air = true;
        }
        if (!m.air) {
            int tool = port.bestTool(m.pos);
            boolean held = tool == -1 || port.toolInHand(tool);
            boolean grounded = grounded(c);
            if (held && port.perTick(m.pos, tool, grounded) >= 1f && !port.held(m.pos)) {
                // Breaks on the START, as a vanilla instant mine: no STOP, so no cooldown before the next block. Its
                // answer is awaited like a STOP's; a block still standing after it gets the usual STOP.
                port.start(m.pos, face);
                port.fakeStart();
                m.stopSeq = port.sequence();
                m.waited = 0;
                m.started = true;
                return;
            }
            // Off the ground a block that is instant on it waits for the landing, as the START will break it then.
            if (held && !grounded && port.perTick(m.pos, tool, true) >= 1f) return;
        }
        port.start(m.pos, face);
        port.fakeStart();
        if (c.doubleBreak()) {
            port.stop(m.pos, face);
            stopSent();
            m.stopSeq = port.sequence();
            m.waited = 0;
            // A STOP on air leaves the server no delayed destroy: no second for a START on air.
            if (!m.air && (second == null || second.broken)) {
                second = new GrimMine(m.pos, m.priority, 1f, m.manual);
                second.started = true;
            }
        }
        m.started = true;
    }

    private void progress(GrimMine m, GrimMineConfig c) {
        m.ticks++;
        if (port.air(m.pos)) {
            m.attempts = 0;
            if (!m.air) {
                if (!c.instant()) m.reset();
                m.broken = true;
            }
            return;
        }
        m.tool = port.bestTool(m.pos);
        if (!m.started || port.unbreakable(m.pos)) return;
        boolean grounded = grounded(c);
        float step = port.perTick(m.pos, m.tool, grounded) / m.speed;
        m.lastStep = step;
        m.progress = Math.min(1f, m.progress + step);
        float cap = port.perTick(m.pos, m.tool, true) / m.speed * m.ticks;
        if (cap < m.progress || m.air) {
            m.progress = Math.min(1f, cap);
            m.air = false;
        }
    }

    /** On the ground as the server counts it: CheckGround off counts as always, CheckFly counts elytra flight as not. */
    private boolean grounded(GrimMineConfig c) {
        return (port.onGround() || !c.checkGround()) && !(port.fallFlying() && c.checkFly());
    }

    private void finish(GrimMine m, GrimMineConfig c) {
        if (!port.selected(m.pos)) return;
        // The last STOP may have broken it already: its block update comes with the server's answer.
        if (m.stopSeq >= 0 && !port.answered(m.stopSeq) && m.waited++ < ACK_WAIT_TICKS) return;
        Direction face = port.face(m.pos);
        if (face == null) return;
        if (m.tool == -1 || port.toolInHand(m.tool)) {
            port.stop(m.pos, face);
        } else {
            if (holding) drop();
            if (!port.stopWith(m.tool, m.pos, face)) return;
        }
        stopSent();
        m.stopSeq = port.sequence();
        m.waited = 0;
        m.attempts++;
        if (m.attempts > c.retryTicks() && (!c.instant() || !m.broken)) m.reset();
    }

    /** Whether the second is over: broken, or held at full progress for MiningTicks ticks. */
    private boolean secondDone(GrimMine m, GrimMineConfig c) {
        if (m.broken) return true;
        if (m.progress < 1f) return false;
        if (m.tool == -1 || port.toolInHand(m.tool)) {
            m.attempts++;
            return m.attempts > c.miningTicks();
        }
        // The held tool left the server's hand (another swap, or a better tool now): hold again below.
        if (holding) drop();
        if (c.autoSwitch() && !holding && !port.usingItem() && port.hold(m.tool)) {
            holding = true;
            m.attempts++;
            return m.attempts > c.miningTicks();
        }
        m.attempts = 0;
        return false;
    }

    public BlockPos primaryPos() { return primary == null ? null : primary.pos; }

    public float primaryProgress() { return primary == null ? 0f : primary.progress; }

    public float primaryPrev() { return primary == null ? 0f : primary.prev; }

    public int primaryTicksLeft() { return ticksLeft(primary); }

    public boolean primaryBroken() { return primary != null && primary.broken; }

    public boolean primaryManual() { return primary != null && primary.manual; }

    public BlockPos secondPos() { return second == null ? null : second.pos; }

    public float secondProgress() { return second == null ? 0f : second.progress; }

    public float secondPrev() { return second == null ? 0f : second.prev; }

    public int secondTicksLeft() { return ticksLeft(second); }

    public boolean holding() { return holding; }

    public boolean owns(BlockPos pos) {
        return pos != null && (pos.equals(primaryPos()) || pos.equals(secondPos()));
    }

    /**
     * Hachimi AutoMine's Wait: a primary still standing, apart from the second. The block the server destroys by
     * itself and the broken primary InstantMine keeps are no mine, or AutoMine would wait for ever.
     */
    public boolean busy() {
        return primary != null && !primary.broken && !port.air(primary.pos)
                && (second == null || !second.pos.equals(primary.pos));
    }

    private static int ticksLeft(GrimMine m) {
        if (m == null) return Integer.MAX_VALUE;
        if (m.progress >= 1f) return 0;
        if (!(m.lastStep > 0f)) return Integer.MAX_VALUE;
        return Math.max(1, (int) Math.ceil((1f - m.progress) / m.lastStep));
    }
}
