package vanita.client.impl.util.player;

import net.minecraft.util.Mth;

import java.util.ArrayDeque;

/**
 * The rotations recently sent to the server (moves and item uses, which the server also takes as your rotation). A
 * teleport that gives one of them back (a setback, an ender pearl landing) only repeats a silent rotation of a module,
 * so MixinClientPacketListener keeps the view instead of turning the camera there.
 */
public final class ServerRotations {
    /** Rotations still in flight; the latest one is kept for good, since the server holds it until a newer one. */
    static final long KEEP_MS = 1000;
    static final float TOLERANCE = 1.0f;
    private static final int MAX = 128;

    private record Sent(float yaw, float pitch, long atMs) {}

    private static final ServerRotations GLOBAL = new ServerRotations();

    private final ArrayDeque<Sent> sent = new ArrayDeque<>();

    ServerRotations() {}

    synchronized void record(long nowMs, float yaw, float pitch) {
        prune(nowMs);
        if (sent.size() >= MAX) sent.pollFirst();
        sent.addLast(new Sent(yaw, pitch, nowMs));
    }

    /** {@code yaw, pitch} is the latest rotation sent, or one sent in the last {@link #KEEP_MS}. */
    synchronized boolean echo(long nowMs, float yaw, float pitch) {
        prune(nowMs);
        for (Sent rotation : sent) {
            if (Math.abs(Mth.wrapDegrees(rotation.yaw() - yaw)) <= TOLERANCE && Math.abs(rotation.pitch() - pitch) <= TOLERANCE) return true;
        }
        return false;
    }

    private void prune(long nowMs) {
        while (sent.size() > 1 && nowMs - sent.peekFirst().atMs() > KEEP_MS) sent.pollFirst();
    }

    /** PacketOrder.sent: a rotation went out. */
    static void sent(float yaw, float pitch) {
        GLOBAL.record(now(), yaw, pitch);
    }

    /** MixinClientPacketListener: the teleport's absolute rotation only repeats one we sent. */
    public static boolean echo(float yaw, float pitch) {
        return GLOBAL.echo(now(), yaw, pitch);
    }

    private static long now() {
        return System.nanoTime() / 1_000_000L;
    }
}
