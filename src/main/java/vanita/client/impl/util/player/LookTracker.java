package vanita.client.impl.util.player;

import net.minecraft.client.player.LocalPlayer;

/**
 * Where the user is looking with the mouse, whatever modules do to the player's rotation: the yaw only follows the
 * mouse (MixinMouseHandler) and the server's own rotation changes (MixinClientPacketListener). A new player starts
 * from its rotation.
 */
public final class LookTracker {
    /** Entity.turn's degrees per mouse unit. */
    private static final float SENSITIVITY = 0.15f;

    private static float yaw;
    private static LocalPlayer tracked;

    private LookTracker() {}

    /** MixinMouseHandler: the mouse turned the player by {@code dx}. */
    public static void turn(LocalPlayer player, double dx) {
        follow(player);
        yaw += (float) dx * SENSITIVITY;
    }

    /** MixinClientPacketListener: the server set the rotation (teleport, rotate). */
    public static void resync(LocalPlayer player) {
        if (player == null) return;
        tracked = player;
        yaw = player.getYRot();
    }

    public static float yaw(LocalPlayer player) {
        follow(player);
        return yaw;
    }

    private static void follow(LocalPlayer player) {
        if (tracked != player) resync(player);
    }
}
