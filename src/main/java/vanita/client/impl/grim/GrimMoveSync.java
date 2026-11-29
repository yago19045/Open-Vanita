package vanita.client.impl.grim;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import vanita.client.impl.modules.categories.client.AntiCheat;

/**
 * Hachimi's MovementSync (analysis 3.2) for GrimV3. While GrimRotation holds a lock, the move and the jump go with
 * the locked rotation, and the keys are turned by (camera yaw - locked yaw) and rounded to -1/0/1, so the
 * PlayerInput packet names keys that, facing the lock, move the player where the camera's keys would. Grim simulates
 * a 26.3 client with the keys of that packet (PredictionEngine.loopVectors), so turning only the yaw is not enough.
 * A sprint goes only forward for Grim: it stops when the turned keys have no forward. Client thread only.
 */
public final class GrimMoveSync {
    private static boolean forward = true;

    private GrimMoveSync() {}

    /** The keys, the move and the jump follow the lock: GrimV3, a lock this tick, not riding. */
    public static boolean applies(LocalPlayer player) {
        return player != null && AntiCheat.grimV3() && GrimRotation.isLocked() && !player.isPassenger();
    }

    /** MixinKeyboardInput, after the InputEvent: the keys this tick's move and PlayerInput packet use. */
    public static Input input(LocalPlayer player, Input keys) {
        if (!applies(player)) {
            forward = true;
            return keys;
        }
        Input turned = rotate(keys, player.getYRot(), GrimRotation.lockedYaw());
        forward = turned.forward();
        return turned;
    }

    /** False when this tick's turned keys have no forward: the sprint stops (MixinLivingEntity, travel HEAD). */
    public static boolean keepsSprint() {
        return forward;
    }

    /** {@code keys} pressed facing {@code cameraYaw}, as keys facing {@code lockedYaw}, with Hachimi's rounding. */
    public static Input rotate(Input keys, float cameraYaw, float lockedYaw) {
        int f = (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0);
        int s = (keys.left() ? 1 : 0) - (keys.right() ? 1 : 0);
        if (f == 0 && s == 0) return keys;
        double delta = Math.toRadians(cameraYaw - lockedYaw);
        double cos = Math.cos(delta);
        double sin = Math.sin(delta);
        long side = Math.round(s * cos - f * sin);
        long ahead = Math.round(f * cos + s * sin);
        return new Input(ahead > 0, ahead < 0, side > 0, side < 0, keys.jump(), keys.shift(), keys.sprint());
    }
}
