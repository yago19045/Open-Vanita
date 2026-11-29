package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.VelocityGuard;
import vanita.client.impl.util.player.VelocityMath;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Knockback and pushes. The knockback is filtered on the client thread, where the motion packet is applied
 * (so packets inside a bundle are covered too); the pushes are hooks in the mixins that ask the static checks.
 */
@AutoService(Module.class)
public class Velocity extends Module {

    public enum Mode { NCP, Strict, GrimV2, GrimV3 }

    /** GrimV3: what is sent to the server after a cancel. */
    public enum Method { Rotation, Sprint, Dig }

    public static Velocity INSTANCE;

    public final EnumSetting<Mode> mode = enm("Mode", "How knockback is handled", Mode.GrimV2);
    public final EnumSetting<Method> method = enm("Method", "GrimV3: the resync after a cancel", () -> mode.get() == Mode.GrimV3, Method.Rotation);
    public final NumberSetting horizontal = num("Horizontal", "Share of the horizontal knockback kept", this::scales, 0, 100, 0, 1, null, null).withSuffix("%");
    public final NumberSetting vertical = num("Vertical", "Share of the vertical knockback kept", this::scales, 0, 100, 0, 1, null, null).withSuffix("%");
    public final BooleanSetting groundOnly = bool("GroundOnly", "Strict: only while on the ground", () -> mode.get() == Mode.Strict, false);
    public final BooleanSetting explosions = bool("Explosions", "NCP/Strict: explosion knockback too, with the same shares", this::scales, true);
    public final BooleanSetting onlyPhased = bool("OnlyPhased", "Grim: only while inside a block", this::grim, true);
    public final BooleanSetting headCovered = bool("HeadCovered", "Grim: only with a block at or over your head", this::grim, false);
    public final NumberSetting setbackDelay = num("SetbackDelay", "Grim: no cancel this soon after a setback", this::grim, 0, 1000, 100, 10, null, null).withSuffix("ms");
    public final NumberSetting backoff = num("Backoff", "Grim: pause after a setback that followed a cancel; 0 turns it off", this::grim, 0.0f, 10.0f, 2.0f, 0.5f, null, null).withSuffix("s");
    public final BooleanSetting conceal = bool("Conceal", "Let the zero velocity right after a setback through", true);
    public final GroupSetting push = group("Push");
    public final BooleanSetting blocks = bool("Blocks", "Not pushed out of the block you are in", true).in(push);
    public final BooleanSetting entities = bool("Entities", "Not pushed by players and mobs", true).in(push);
    public final BooleanSetting liquids = bool("Liquids", "Not pushed by water or lava", false).in(push);
    public final BooleanSetting fishingRod = bool("FishingRod", "Not pulled by fishing hooks", true).in(push);

    private final VelocityGuard guard = new VelocityGuard();
    /** Set on the network thread by a setback; the next knockback packet reads it. */
    private volatile boolean concealPending;
    /** A Grim cancel happened; the resync goes out on the next tick. Client thread. */
    private boolean resyncPending;
    /** What the server last received from us, so a resync repeats it instead of the client's own state. */
    private volatile double sentX, sentY, sentZ;
    private volatile float sentYaw, sentPitch;
    private volatile boolean sentOnGround, hasSent;

    public Velocity() {
        super("Velocity", "Cancels knockback and pushes", Category.MOVEMENT);
        INSTANCE = this;
        listen(PacketEvent.Receive.class, this::onReceive);
        listen(PacketEvent.Send.class, this::onSend);
    }

    @Override
    public void onEnable() {
        guard.reset();
        concealPending = false;
        resyncPending = false;
    }

    /** A cancel still waiting for its resync gets it now, or the server keeps the missing knockback. */
    @Override
    public void onDisable() {
        if (resyncPending) sendResync();
        resyncPending = false;
    }

    @Override
    public void onTick() {
        if (!resyncPending) return;
        resyncPending = false;
        sendResync();
    }

    /** Client thread, from handleSetEntityMotion: the motion for the local player, or null to drop it. */
    public static Vec3 filter(Vec3 movement) {
        Velocity module = INSTANCE;
        if (module == null || !module.isEnabled()) return movement;
        return module.filterKnockback(movement);
    }

    /**
     * Client thread, from handleExplosion: the explosion's push on the local player, or null to drop it. Only NCP and
     * Strict touch it; on Grim servers the boots already take care of explosions.
     */
    public static Vec3 filterExplosion(Vec3 knockback) {
        Velocity module = INSTANCE;
        if (module == null || !module.isEnabled() || !module.explosions.get()) return knockback;
        LocalPlayer player = MC.player;
        if (player == null) return knockback;
        return switch (module.mode.get()) {
            case NCP -> module.scale(knockback);
            case Strict -> module.strictApplies(player) ? module.scale(knockback) : knockback;
            case GrimV2, GrimV3 -> knockback;
        };
    }

    /** Client thread, from handleHurtAnimation: GrimV3 Sprint toggles sprint on the server as the hit lands. */
    public static void onHurt(int entityId) {
        Velocity module = INSTANCE;
        if (module == null || !module.isEnabled()) return;
        LocalPlayer player = MC.player;
        if (player == null || entityId != player.getId()) return;
        if (module.mode.get() != Mode.GrimV3 || module.method.get() != Method.Sprint) return;
        if (!module.grimApplies(player, Util.getMillis())) return;
        Input sent = player.getLastSentInput();
        // The toggle, then the input the server had, so its view of the keys ends up unchanged.
        send(new ServerboundPlayerInputPacket(new Input(sent.forward(), sent.backward(), sent.left(), sent.right(),
                sent.jump(), sent.shift(), !sent.sprint())));
        send(new ServerboundPlayerInputPacket(sent));
    }

    public static boolean noBlockPush() {
        return active() && INSTANCE.blocks.get();
    }

    public static boolean noEntityPush() {
        return active() && INSTANCE.entities.get();
    }

    public static boolean noLiquidPush() {
        return active() && INSTANCE.liquids.get();
    }

    public static boolean noRodPull() {
        return active() && INSTANCE.fishingRod.get();
    }

    private static boolean active() {
        Velocity module = INSTANCE;
        return module != null && module.isEnabled();
    }

    /** Network thread: setbacks feed the Grim guard and arm Conceal. */
    private void onReceive(PacketEvent.Receive event) {
        if (event.packet() instanceof ClientboundPlayerPositionPacket) {
            guard.onSetback(Util.getMillis(), (long) (backoff.getDouble() * 1000.0));
            if (conceal.get()) concealPending = true;
        }
    }

    private void onSend(PacketEvent.Send event) {
        if (!(event.packet() instanceof ServerboundMovePlayerPacket packet)) return;
        if (packet.hasPosition()) {
            sentX = packet.getX(sentX);
            sentY = packet.getY(sentY);
            sentZ = packet.getZ(sentZ);
            hasSent = true;
        }
        if (packet.hasRotation()) {
            sentYaw = packet.getYRot(sentYaw);
            sentPitch = packet.getXRot(sentPitch);
        }
        sentOnGround = packet.isOnGround();
    }

    private Vec3 filterKnockback(Vec3 movement) {
        if (concealPending) {
            concealPending = false;
            if (movement.lengthSqr() == 0.0) return movement;
        }
        LocalPlayer player = MC.player;
        if (player == null) return movement;
        return switch (mode.get()) {
            case NCP -> scale(movement);
            case Strict -> strictApplies(player) ? scale(movement) : movement;
            case GrimV2, GrimV3 -> grimCancels(player) ? null : movement;
        };
    }

    private boolean strictApplies(LocalPlayer player) {
        return phased(player) && (!groundOnly.get() || player.onGround());
    }

    /** Null when both shares are 0: the packet is dropped instead of scaled to nothing. */
    private Vec3 scale(Vec3 movement) {
        double h = horizontal.getDouble();
        double v = vertical.getDouble();
        if (VelocityMath.cancels(h, v)) return null;
        double fh = VelocityMath.factor(h);
        return new Vec3(movement.x * fh, movement.y * VelocityMath.factor(v), movement.z * fh);
    }

    private boolean grimCancels(LocalPlayer player) {
        long now = Util.getMillis();
        if (!grimApplies(player, now)) return false;
        guard.onCancel(now);
        // Sprint sent its packets with the hurt; the other resyncs follow the cancel.
        if (mode.get() == Mode.GrimV2 || method.get() != Method.Sprint) resyncPending = true;
        return true;
    }

    private boolean grimApplies(LocalPlayer player, long now) {
        if (!guard.allows(now, setbackDelay.getLong())) return false;
        if (onlyPhased.get() && !phased(player)) return false;
        return !headCovered.get() || headCovered(player);
    }

    /**
     * Repeats the last position and rotation the server has. Dig (GrimV2, GrimV3 Dig) adds a STOP_DESTROY_BLOCK
     * on the head block, or the feet block while crawling; Rotation moves the pitch by a hair instead.
     */
    private void sendResync() {
        LocalPlayer player = MC.player;
        if (player == null || MC.getConnection() == null) return;
        boolean dig = mode.get() == Mode.GrimV2 || method.get() == Method.Dig;
        boolean known = hasSent;
        double x = known ? sentX : player.getX();
        double y = known ? sentY : player.getY();
        double z = known ? sentZ : player.getZ();
        float yaw = known ? sentYaw : player.getYRot();
        float pitch = known ? sentPitch : player.getXRot();
        boolean onGround = known ? sentOnGround : player.onGround();
        if (!dig) pitch = VelocityMath.nudgePitch(pitch);
        send(new ServerboundMovePlayerPacket.PosRot(x, y, z, yaw, pitch, onGround, player.horizontalCollision));
        if (dig) {
            BlockPos pos = player.isVisuallyCrawling() ? player.blockPosition() : player.blockPosition().above();
            send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, Direction.DOWN));
        }
    }

    private static void send(Packet<?> packet) {
        if (MC.getConnection() != null) MC.getConnection().send(packet);
    }

    /** The body really overlaps a block's collision shape; a slab or carpet it only touches does not count. */
    private static boolean phased(LocalPlayer player) {
        AABB box = player.getBoundingBox().deflate(1.0E-3);
        Level level = player.level();
        VoxelShape body = Shapes.create(box);
        for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ),
                Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
            VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (!shape.isEmpty() && Shapes.joinIsNotEmpty(body, shape.move(pos), BooleanOp.AND)) return true;
        }
        return false;
    }

    private static boolean headCovered(LocalPlayer player) {
        Level level = player.level();
        BlockPos head = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
        return solid(level, head) || solid(level, head.above());
    }

    private static boolean solid(Level level, BlockPos pos) {
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private boolean scales() {
        return mode.get() == Mode.NCP || mode.get() == Mode.Strict;
    }

    private boolean grim() {
        return mode.get() == Mode.GrimV2 || mode.get() == Mode.GrimV3;
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
