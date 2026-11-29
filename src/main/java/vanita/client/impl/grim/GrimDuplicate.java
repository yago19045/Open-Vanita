package vanita.client.impl.grim;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;

/**
 * The 1.17 duplicate PosRot and whether it is safe now. Through ViaFabricPlus Grim sees the client as 1.20.4: no
 * ClientTickEnd, no TickTimer, and the 1.17-1.20 duplicate rule of CheckManagerListener.isDuplicatePacket applies. A
 * PosRot whose onGround equals the last accepted packet's and whose position is within the movement threshold of the
 * last position is a duplicate: Grim simulates no movement for it and applies only the new yaw/pitch. That is a silent
 * rotation.
 * <p>
 * The values repeated are the last movement packet that really went out (not cancelled), not LocalPlayer's xLast:
 * after a server teleport the client sends the accepted position from the packet handler, while xLast keeps the old
 * one until the next sendPosition, and the GrimTick aims come in between. A teleport received blocks the duplicate
 * until a movement packet with a position follows it. Sends come from the client thread, the teleport flag from the
 * network thread.
 */
public final class GrimDuplicate {
    /** True until the first movement packet with a position after a join, a respawn or a server teleport. */
    private static volatile boolean teleportPending = true;
    private static double x;
    private static double y;
    private static double z;
    private static boolean onGround;
    private static boolean horizontalCollision;

    private GrimDuplicate() {}

    /** MixinConnection, network thread: a ClientboundPlayerPositionPacket came in; the last sent position is no longer Grim's. */
    public static void onTeleport() {
        teleportPending = true;
    }

    /** MixinConnection: a movement packet went out and was not cancelled; its values are the ones to repeat. */
    public static void onMovementSent(ServerboundMovePlayerPacket packet) {
        onGround = packet.isOnGround();
        horizontalCollision = packet.horizontalCollision();
        if (!packet.hasPosition()) return;
        x = packet.getX(0);
        y = packet.getY(0);
        z = packet.getZ(0);
        teleportPending = false;
    }

    /** MixinMinecraft: leaving the world. */
    public static void reset() {
        teleportPending = true;
    }

    /** True when a duplicate PosRot would be read as rotation only. */
    public static boolean usable(boolean passenger) {
        return !passenger && !teleportPending;
    }

    /** The duplicate of the last movement packet sent, with this rotation. */
    public static ServerboundMovePlayerPacket.PosRot duplicate(float yaw, float pitch) {
        return packet(x, y, z, yaw, pitch, onGround, horizontalCollision);
    }

    /** A PosRot with exactly these values, the pitch clamped to [-90, 90]. */
    public static ServerboundMovePlayerPacket.PosRot packet(double x, double y, double z, float yaw, float pitch, boolean onGround, boolean horizontalCollision) {
        return new ServerboundMovePlayerPacket.PosRot(x, y, z, yaw, Mth.clamp(pitch, -90f, 90f), onGround, horizontalCollision);
    }
}
