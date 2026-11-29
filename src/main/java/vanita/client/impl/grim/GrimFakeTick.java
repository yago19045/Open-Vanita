package vanita.client.impl.grim;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.player.Input;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.mixin.LocalPlayerAccessor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The test of analysis 10.2's restricted B, armed by .faketick in GrimV3. Standing still, a whole tick is held back
 * (no movement packet, no ClientTickEnd, no keys); at the next tick's HEAD a Rot with a rotation R and the last
 * packet's onGround goes out with its own ClientTickEnd, and that tick's own packet turns back to the real rotation,
 * never R again (AimDuplicateLook). Two ticks, two tick packets: Grim's Timer balance stays. Nothing uses the fake
 * tick yet; the user watches for setbacks on hvhtiers. Client thread only.
 */
public final class GrimFakeTick {
    public enum Step { NONE, WITHHOLD, FAKE, ABORT }

    /** Ticks between two rounds, so each one can be watched on its own. */
    static final int GAP = 10;
    /** R is the real yaw turned by this much: never the real rotation, never the one sent before. */
    static final float TURN = 90f;

    private static int rounds;
    private static int wait;
    private static boolean withholding;

    private GrimFakeTick() {}

    /** .faketick: {@code count} rounds from the next tick the player stands still. */
    public static void arm(int count) {
        rounds = Math.max(0, count);
        wait = 0;
        withholding = false;
    }

    /** .faketick stop, a disconnect, or leaving GrimV3. */
    public static void stop() {
        rounds = 0;
        wait = 0;
        withholding = false;
    }

    public static int rounds() {
        return rounds;
    }

    /** This tick is held back: no sendChanges, no ClientTickEnd, no keys (the mixins ask). */
    public static boolean withholds() {
        return withholding;
    }

    /** One step per tick, at LocalPlayer.tick HEAD; {@code still}: the player is where the server has it, unmoving. */
    static Step next(boolean still) {
        if (withholding) {
            withholding = false;
            wait = GAP;
            if (!still) return Step.ABORT;
            rounds--;
            return Step.FAKE;
        }
        if (rounds <= 0) return Step.NONE;
        if (wait > 0) {
            wait--;
            return Step.NONE;
        }
        if (!still) return Step.NONE;
        withholding = true;
        return Step.WITHHOLD;
    }

    /** MixinLocalPlayer, LocalPlayer.tick HEAD, before GrimTick. */
    public static void beforeTick() {
        if (rounds <= 0 && !withholding) return;
        LocalPlayer player = MC.player;
        ClientPacketListener connection = MC.getConnection();
        if (player == null || connection == null || !AntiCheat.grimV3()) {
            stop();
            return;
        }
        switch (next(still(player))) {
            case FAKE -> sendFake(player, connection);
            case ABORT -> ChatUtil.sendInfo("faketick", "You moved in the held tick; trying again");
            default -> {
            }
        }
    }

    /** The Rot with R and its own ClientTickEnd; vanilla's last rotation becomes R, so this tick's packet turns back. */
    private static void sendFake(LocalPlayer player, ClientPacketListener connection) {
        LocalPlayerAccessor last = (LocalPlayerAccessor) player;
        float yaw = player.getYRot() + TURN;
        float pitch = player.getXRot();
        connection.send(new ServerboundMovePlayerPacket.Rot(yaw, pitch, last.vanita$getLastOnGround(), last.vanita$getLastHorizontalCollision()));
        connection.send(ServerboundClientTickEndPacket.INSTANCE);
        last.vanita$setYRotLast(yaw);
        last.vanita$setXRotLast(pitch);
        ChatUtil.sendInfo("faketick", "Fake tick sent, " + rounds + " left");
    }

    /** On the ground where the server has it, no horizontal speed, no keys, no item in use, not riding or gliding. */
    private static boolean still(LocalPlayer player) {
        LocalPlayerAccessor last = (LocalPlayerAccessor) player;
        return player.onGround() && last.vanita$getLastOnGround()
                && player.getDeltaMovement().horizontalDistanceSqr() < 1.0e-8
                && player.input.keyPresses.equals(Input.EMPTY)
                && !player.isUsingItem() && !player.isPassenger() && !player.isFallFlying()
                && player.getX() == last.vanita$getXLast()
                && player.getY() == last.vanita$getYLast()
                && player.getZ() == last.vanita$getZLast();
    }
}
