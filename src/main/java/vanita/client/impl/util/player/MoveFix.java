package vanita.client.impl.util.player;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import vanita.client.impl.modules.categories.client.AntiCheat;

/**
 * Mio's MovementSync. Grim simulates the move with the yaw of the movement packet; when the AimArbiter turns that
 * packet away from the real yaw, a move made with the real yaw matches none of the key presses Grim tries, and it sets
 * you back (stuck walking, a jump that does not go). The move and the jump go with the aim's yaw turned by the multiple
 * of 45 degrees closest to the real yaw: your keys turned by that much are keys Grim tries with the aim. Sprint stops
 * when the turn is not 0, as the move is then not forward for Grim. Not in GrimV3, where GrimMoveSync turns the keys
 * instead. Client thread.
 */
public final class MoveFix {
    private static final int STEP = 45;

    private MoveFix() {}

    /** The yaw this tick's move and jump go with; NaN when the packet keeps the real yaw (or you glide or ride). */
    public static float moveYaw(LocalPlayer player) {
        // GrimV3 moves with GrimMoveSync; a request made after this tick's lock is the next tick's.
        if (AntiCheat.grimV3()) return Float.NaN;
        if (player.isFallFlying() || player.isPassenger()) return Float.NaN;
        float[] aim = AimArbiter.current();
        if (aim == null) return Float.NaN;
        float yaw = snap(aim[0], player.getYRot());
        return yaw == player.getYRot() ? Float.NaN : yaw;
    }

    /** The aim's yaw plus the multiple of 45 degrees closest to {@code real}; the smallest turn wins a tie. */
    public static float snap(float aim, float real) {
        float best = aim;
        float bestDiff = Float.MAX_VALUE;
        for (int turn = 0; turn < 360; turn += STEP) {
            float yaw = aim + turn;
            float diff = Mth.degreesDifferenceAbs(yaw, real);
            if (diff < bestDiff) {
                best = yaw;
                bestDiff = diff;
            }
        }
        return best;
    }

    /** The move is not forward for the aim: {@code moveYaw} is the aim turned by something other than a lap. */
    public static boolean sideways(float moveYaw, float aim) {
        return Mth.degreesDifferenceAbs(moveYaw, aim) > 1.0e-3f;
    }
}
