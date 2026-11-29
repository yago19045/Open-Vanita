package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.InputEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.TickPostEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.BaritoneBridge;

import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's ObstaclePasser: holds forward along your yaw (rounded when turned on), with ElytraFly or Speed. When you hit a
 * wall, land, or get set back three times in a second, Baritone walks you to a point Distance ahead on your highway
 * (UseModePath) or straight line, then the flight goes on. Needs Baritone installed; without it, it only holds forward.
 */
@AutoService(Module.class)
public class ObstaclePasser extends Module {
    public final BooleanSetting useModePath = bool("UseModePath", "Paths along the axis or diagonal highway you face", true);
    public final BooleanSetting waitChunks = bool("WaitChunks", "Stops while the chunks around you load", true);
    public final NumberSetting targetY = num("TargetY", "Height of the path's goal", -1, 320, -1, 1, "~", null);
    public final NumberSetting distance = num("Distance", "How far ahead the goal is", 6, 100, 50, 1);

    private final List<Long> teleports = new ArrayList<>();
    private float yaw;
    private BlockPos origin;
    private long chunksLoadedAt;
    private boolean synced;
    private boolean jumpAfter;
    private int cooldown;
    private int groundTicks;

    public ObstaclePasser() {
        super("ObstaclePasser", "Passes obstacles in your way; needs ElytraFly or Speed", Category.MOVEMENT);
        listen(TickPostEvent.class, e -> onTickPost());
        listen(InputEvent.class, this::onInput);
        listen(PacketEvent.Receive.class, e -> {
            if (e.packet() instanceof ClientboundTeleportEntityPacket) MC.execute(() -> teleports.add(System.currentTimeMillis()));
        });
    }

    @Override
    public void onEnable() {
        if (MC.player == null) {
            disable();
            return;
        }
        synced = false;
        jumpAfter = false;
        cooldown = 0;
        yaw = Math.round(MC.player.getYRot());
        origin = MC.player.blockPosition();
        teleports.clear();
    }

    @Override
    public void onDisable() {
        BaritoneBridge.cancelAll();
    }

    /** Baritone is walking you around something. */
    public boolean pathing() {
        return BaritoneBridge.isPathing();
    }

    @Override
    public void onTick() {
        if (MC.player != null && !pathing()) MC.player.setYRot(yaw);
    }

    private void onInput(InputEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || (waitChunks.get() && System.currentTimeMillis() - chunksLoadedAt >= 750) || pathing()) return;
        ElytraFly elytraFly = Manager.MODULE.get(ElytraFly.class);
        boolean flyOn = elytraFly != null && elytraFly.isEnabled();
        if ((jumpAfter && flyOn) || (!player.isFallFlying() && flyOn)) event.jump(true);
        event.forward(true);
    }

    private void onTickPost() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) return;
        groundTicks = player.onGround() ? groundTicks + 1 : 0;
        if (chunksLoaded(player)) chunksLoadedAt = System.currentTimeMillis();
        if (!pathing()) {
            synced = false;
        } else if (!synced) {
            synced = true;
            Input keys = player.input.keyPresses;
            player.connection.send(new ServerboundPlayerInputPacket(new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), true, keys.sprint())));
            player.connection.send(new ServerboundPlayerInputPacket(new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), false, keys.sprint())));
        }
        if (cooldown > 0) cooldown--;
        long now = System.currentTimeMillis();
        teleports.removeIf(t -> now > t + 1000);
        BlockPos goal = BaritoneBridge.goal();
        if (pathing() && goal != null && Math.hypot(player.getX() - (goal.getX() + 0.5), player.getZ() - (goal.getZ() + 0.5)) <= 1) {
            BaritoneBridge.cancelAll();
            cooldown = 10;
            ElytraFly elytraFly = Manager.MODULE.get(ElytraFly.class);
            if (elytraFly != null && elytraFly.isEnabled()) jumpAfter = true;
        }
        if (!shouldPath(player) || pathing()) return;
        teleports.clear();
        int y = targetY.getInt() == -1 ? origin.getY() : targetY.getInt();
        BlockPos target = null;
        if (useModePath.get()) {
            for (int i = 5; i < distance.getInt(); i++) {
                BlockPos base = highway(player, i);
                target = new BlockPos(base.getX(), y, base.getZ());
                if (solid(target.below())) break;
            }
        } else {
            Vec3 from = Vec3.atBottomCenterOf(origin);
            Vec3 direction = Vec3.directionFromRotation(0, yaw);
            BlockPos along = BlockPos.containing(from.add(direction.scale(Math.hypot(player.getX() - from.x, player.getZ() - from.z))));
            for (int i = 5; i < distance.getInt(); i++) {
                target = along.offset(BlockPos.containing(direction.scale(i)));
                if (solid(target.below())) break;
            }
            if (target != null) target = new BlockPos(target.getX(), y, target.getZ());
        }
        if (target != null) BaritoneBridge.pathTo(target);
    }

    private boolean shouldPath(LocalPlayer player) {
        if (cooldown > 0) return false;
        ElytraFly elytraFly = Manager.MODULE.get(ElytraFly.class);
        boolean landed = !ElytraFly.reallyFlying(player) && groundTicks > 3 && player.onGround() && elytraFly != null && elytraFly.isEnabled();
        return player.horizontalCollision || teleports.size() > 3 || landed;
    }

    private static boolean solid(BlockPos pos) {
        return !MC.level.getBlockState(pos).getCollisionShape(MC.level, pos).isEmpty();
    }

    private boolean chunksLoaded(LocalPlayer player) {
        if (!waitChunks.get()) return true;
        ChunkPos center = player.chunkPosition();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                if (!MC.level.getChunkSource().hasChunk(center.x() + x, center.z() + z)) return false;
            }
        }
        return true;
    }

    /** The point {@code i} blocks ahead on the axis or diagonal highway your yaw's octant faces. */
    private BlockPos highway(LocalPlayer player, int i) {
        int octant = (int) Math.floor(yaw * 8 / 360 + 0.5) & 7;
        int far = (int) Math.max(Math.abs(player.getX()), Math.abs(player.getZ()));
        int dx = (int) (far * Math.signum(player.getX()));
        int dz = (int) (far * Math.signum(player.getZ()));
        return switch (octant) {
            case 0 -> BlockPos.containing(0, 0, player.getZ() + i);
            case 1 -> BlockPos.containing(dx - i, 0, dz + i);
            case 2 -> BlockPos.containing(player.getX() - i, 0, 0);
            case 3 -> BlockPos.containing(dx - i, 0, dz - i);
            case 4 -> BlockPos.containing(0, 0, player.getZ() - i);
            case 5 -> BlockPos.containing(dx + i, 0, dz - i);
            case 6 -> BlockPos.containing(player.getX() + i, 0, 0);
            default -> BlockPos.containing(dx + i, 0, dz + i);
        };
    }
}
