package vanita.client.impl.util.player;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import vanita.client.impl.grim.GrimDuplicate;
import vanita.client.impl.grim.GrimRotation;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.modules.categories.player.Phase;
import vanita.client.mixin.LocalPlayerAccessor;

import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The single owner of the rotation the movement packet carries. Modules ask for an aim during UpdateEvent
 * (LocalPlayer.aiStep HEAD); MixinLocalPlayer.sendPosition sends the winner, and every request ends with the tick.
 * Client thread only.
 * In GrimV3 every request goes to GrimRotation (spec 4.3): the lock, not this list, picks the packet's rotation. The instant aims
 * (sendNow, sendSilent, silent) are the 1.20.4 duplicate PosRot instead: Grim sees the client as 1.20.4 through ViaFabricPlus and
 * applies a duplicate as rotation only, so they neither take the lock nor collapse into one rotation a tick.
 */
public final class AimArbiter {
    /** SelfFill's block goes looking straight down: nothing else may turn that packet. */
    public static final int SELF_FILL = 50;
    /** AutoMace steers the elytra by the real look: the packet must carry the same, or the glide desyncs. */
    public static final int AUTO_MACE = 45;
    /** Arrows' AutoShoot looks straight up for one shot. */
    public static final int ARROWS = 40;
    /** One packet for one throw, and the pearl it follows is gone in seconds. */
    public static final int PEARL_FOLLOW = 38;
    /** AutoSpear lines the charge up with the enemy, then turns away to come round again. */
    public static final int AUTO_SPEAR = 35;
    public static final int AUTO_CRYSTAL = 30;
    /** Below the AutoCrystal: a crystal hit may turn one packet away from the block under you. */
    public static final int SCAFFOLD = 25;
    public static final int SPEEDMINE = 20;
    public static final int AUTO_EXP = 15;
    public static final int KILL_AURA = 10;
    /** ElytraFly and the Movement modules turn the packet only when no combat module does. */
    public static final int MOVEMENT = 5;
    /** AutoFarm and Nuker: work that can wait for a free packet. */
    public static final int PLAYER = 8;

    public record Request(Object owner, int priority, float yaw, float pitch) {}

    private static final List<Request> REQUESTS = new ArrayList<>();
    private static boolean silentSent;
    private static int silentPriority;

    private AimArbiter() {}

    /** GrimV3: GrimRotation owns the rotation. */
    private static boolean grim() {
        return AntiCheat.grimV3();
    }

    /** This tick's aim for {@code owner}. The highest priority wins; the first request wins a tie. */
    private static float[] sent;

    public static void request(Object owner, int priority, float yaw, float pitch) {
        if (grim()) {
            GrimRotation.request(owner, priority, yaw, pitch);
            return;
        }
        REQUESTS.add(new Request(owner, priority, yaw, pitch));
    }

    /** The winning {yaw, pitch}, or null. */
    public static float[] current() {
        if (grim()) {
            float[] phase = Phase.aim();
            if (phase != null) return phase;
            GrimRotation.Request request = GrimRotation.current();
            return request == null ? null : new float[]{request.yaw(), request.pitch()};
        }
        Request winner = winner();
        return winner == null ? null : new float[]{winner.yaw(), winner.pitch()};
    }

    /** MixinLocalPlayer, sendPosition: the yaw the movement packet carries. */
    public static float yaw(float real) {
        if (grim()) return GrimRotation.yaw(real);
        Request winner = winner();
        return winner == null ? real : winner.yaw();
    }

    /** MixinLocalPlayer, sendPosition: the pitch the movement packet carries. */
    public static float pitch(float real) {
        if (grim()) return GrimRotation.pitch(real);
        Request winner = winner();
        return winner == null ? real : winner.pitch();
    }

    /** True when another owner's aim goes out this tick, so an action by {@code owner} would face the wrong way. */
    public static boolean outranked(Object owner) {
        if (grim()) {
            if (Phase.aim() != null) return owner != Phase.INSTANCE;
            return GrimRotation.outranked(owner);
        }
        Request winner = winner();
        return winner != null && winner.owner() != owner;
    }

    /** The {yaw, pitch} the last movement packet carried when an aim turned it, or null when it carried the real look. */
    public static float[] sent() {
        return sent;
    }

    /** MixinLocalPlayer, end of LocalPlayer.sendChanges: this tick's movement packet is out. */
    public static void clear() {
        sent = current();
        REQUESTS.clear();
        silentSent = false;
        GrimRotation.endTick();
    }

    /**
     * Sends the aim at once, ahead of this tick's movement packet. The last rotation vanilla remembers becomes this
     * aim, so its next sendPosition turns back to the real one.
     */
    public static void sendNow(float yaw, float pitch) {
        // GrimV3: the aim is the 1.20.4 duplicate PosRot, rotation only.
        if (grim()) {
            sendDuplicate(yaw, pitch);
            return;
        }
        LocalPlayer player = MC.player;
        if (player == null || MC.getConnection() == null) return;
        LocalPlayerAccessor accessor = (LocalPlayerAccessor) player;
        if (AntiCheat.sensFix()) {
            double sens = MC.options.sensitivity().get();
            yaw = RotationMath.gcdSnap(accessor.vanita$getYRotLast(), yaw, sens);
            pitch = Mth.clamp(RotationMath.gcdSnap(accessor.vanita$getXRotLast(), pitch, sens), -90f, 90f);
        }
        boolean onGround = vanita.client.impl.util.world.MiningMath.isGrounded(player);
        if (AntiCheat.fullRotation()) {
            MC.getConnection().send(new ServerboundMovePlayerPacket.PosRot(player.getX(), player.getY(), player.getZ(), yaw, pitch, onGround, player.horizontalCollision));
        } else {
            MC.getConnection().send(new ServerboundMovePlayerPacket.Rot(yaw, pitch, onGround, player.horizontalCollision));
        }
        accessor.vanita$setYRotLast(yaw);
        accessor.vanita$setXRotLast(pitch);
    }

    /**
     * The aim in its own full movement packet, ahead of this tick's, with a hair of pitch so it is never a duplicate.
     * This tick's packet then always carries a rotation, turning back.
     */
    public static void sendSilent(float yaw, float pitch) {
        // GrimV3: the aim is the 1.20.4 duplicate PosRot, rotation only; no pitch hair, the duplicate is the point.
        if (grim()) {
            sendDuplicate(yaw, pitch);
            return;
        }
        LocalPlayer player = MC.player;
        if (player == null || MC.getConnection() == null) return;
        float sent = net.minecraft.util.Mth.clamp(pitch + (float) ((Math.random() * 2.0 - 1.0) * 0.001f), -90f, 90f);
        MC.getConnection().send(new ServerboundMovePlayerPacket.PosRot(player.getX(), player.getY(), player.getZ(), yaw, sent, vanita.client.impl.util.world.MiningMath.isGrounded(player), true));
        LocalPlayerAccessor accessor = (LocalPlayerAccessor) player;
        accessor.vanita$setYRotLast(yaw);
        accessor.vanita$setXRotLast(sent - 4f);
    }

    /** {@link #sendSilent}, once a tick unless a higher priority asks; in GrimV3 that is the 1.20.4 duplicate PosRot. */
    public static void silent(int priority, float yaw, float pitch) {
        if (silentSent && priority <= silentPriority) return;
        sendSilent(yaw, pitch);
        silentSent = true;
        silentPriority = priority;
    }

    /** GrimV3 (1.20.4 through ViaFabricPlus): the aim in a PosRot that repeats the last sent movement packet's position and onGround, which Grim reads as a 1.17 duplicate, rotation only. */
    private static void sendDuplicate(float yaw, float pitch) {
        // MC is null outside a running game (the unit tests).
        LocalPlayer player = MC == null ? null : MC.player;
        if (player == null || MC.getConnection() == null) return;
        if (!GrimDuplicate.usable(player.isPassenger())) {
            // No confirmed position to repeat: the aim rides this tick's lock instead.
            GrimRotation.request(null, GrimRotation.INSTANT, yaw, pitch);
            return;
        }
        LocalPlayerAccessor accessor = (LocalPlayerAccessor) player;
        if (AntiCheat.sensFix()) {
            double sens = MC.options.sensitivity().get();
            yaw = RotationMath.gcdSnap(accessor.vanita$getYRotLast(), yaw, sens);
            pitch = RotationMath.gcdSnap(accessor.vanita$getXRotLast(), pitch, sens);
        }
        // The last packet that went out, not xLast: after a teleport xLast is stale until the next sendPosition.
        ServerboundMovePlayerPacket.PosRot packet = GrimDuplicate.duplicate(yaw, pitch);
        MC.getConnection().send(packet);
        accessor.vanita$setYRotLast(packet.getYRot(0f));
        accessor.vanita$setXRotLast(packet.getXRot(0f));
    }

    /** The highest priority; the first request wins a tie. Null when there is none. */
    public static Request pick(List<Request> requests) {
        Request best = null;
        for (Request request : requests) {
            if (best == null || request.priority() > best.priority()) best = request;
        }
        return best;
    }

    /** Phase's pearl aim wins its tick over every request. */
    private static Request winner() {
        float[] phase = Phase.aim();
        if (phase != null) return new Request(Phase.INSTANCE, Integer.MAX_VALUE, phase[0], phase[1]);
        return pick(REQUESTS);
    }
}
