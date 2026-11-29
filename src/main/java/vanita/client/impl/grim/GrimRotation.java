package vanita.client.impl.grim;

import java.util.HashSet;
import java.util.Set;

/**
 * Hachimi's MovementTracker (analysis 3.1): the rotation this tick's movement packet carries in GrimV3. A module asks
 * with {@link #request}; the highest priority wins and a later request of the same priority replaces the earlier
 * one. {@link #lock} takes the winner for this tick once every module has asked (LocalPlayer.aiStep HEAD, after the
 * UpdateEvent); a request made after the lock waits for the next tick's, and its owner is {@link #outranked} until
 * then. The lock ends with this tick's movement
 * packet ({@link #endTick}). A request lasts one tick. There is no extra rotation packet: Grim validates a place or
 * an attack against the movement packet after it (analysis 10.4, 10.9). Client thread only.
 */
public final class GrimRotation {
    /** Hachimi's priorities (analysis 3.1). */
    public static final int SPEEDMINE = 9999;
    public static final int SURROUND = 950;
    public static final int SELF_TRAP = 950;
    public static final int AUTO_TRAP = 900;
    public static final int AUTO_POTION = 900;
    public static final int AUTO_CRYSTAL = 750;
    public static final int DEFAULT = 100;
    /**
     * AimArbiter.sendNow, sendSilent and silent in GrimV3: the old instant aim becomes this tick's lock, as an extra
     * movement packet gets a TickTimer setback (analysis 10.1). Only Integer.MAX_VALUE beats it.
     */
    public static final int INSTANT = Integer.MAX_VALUE - 1;

    public record Request(Object owner, int priority, float yaw, float pitch) {}

    private static Request pending;
    private static Request locked;
    /** This tick's lock is taken: the packet's rotation is settled, whether locked or real. */
    private static boolean lockTaken;
    /** Owners whose request came after this tick's lock. */
    private static final Set<Object> LATE = new HashSet<>();

    private GrimRotation() {}

    /** Asks for this rotation in the next lock. Hachimi also lets Integer.MAX_VALUE in over anything; >= does that. */
    public static void request(Object owner, int priority, float yaw, float pitch) {
        if (pending == null || priority >= pending.priority()) pending = new Request(owner, priority, yaw, pitch);
        if (lockTaken && owner != null) LATE.add(owner);
    }

    /** MixinLocalPlayer, LocalPlayer.aiStep HEAD after the UpdateEvent: this tick's rotation; the request ends. */
    public static void lock() {
        locked = pending;
        pending = null;
        lockTaken = true;
        LATE.clear();
    }

    /** This tick's move, keys and movement packet follow a locked rotation. */
    public static boolean isLocked() {
        return locked != null;
    }

    /** The locked yaw; only while {@link #isLocked}. */
    public static float lockedYaw() {
        return locked.yaw();
    }

    /** The locked pitch; only while {@link #isLocked}. */
    public static float lockedPitch() {
        return locked.pitch();
    }

    /**
     * Before the lock, the request that would win it; after the lock, this tick's lock, or null when the packet carries
     * the real rotation.
     */
    public static Request current() {
        return lockTaken ? locked : pending;
    }

    /** The yaw this tick's movement packet carries. */
    public static float yaw(float real) {
        return locked == null ? real : locked.yaw();
    }

    /** The pitch this tick's movement packet carries. */
    public static float pitch(float real) {
        return locked == null ? real : locked.pitch();
    }

    /**
     * True when an action by {@code owner} would not face this tick's packet rotation as it asked: another owner's lock
     * goes out, or its own request came after the lock and waits for the next tick.
     */
    public static boolean outranked(Object owner) {
        if (lockTaken) return locked != null ? locked.owner() != owner : LATE.contains(owner);
        Request current = pending;
        return current != null && current.owner() != owner;
    }

    /** MixinLocalPlayer, end of LocalPlayer.sendChanges: the locked packet is out. A later request stays pending. */
    public static void endTick() {
        locked = null;
        lockTaken = false;
        LATE.clear();
    }

    /** Out of GrimV3: nothing is pending or locked. */
    public static void reset() {
        pending = null;
        locked = null;
        lockTaken = false;
        LATE.clear();
    }
}
