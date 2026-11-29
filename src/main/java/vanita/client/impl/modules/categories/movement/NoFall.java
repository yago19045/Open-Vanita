package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.Swings;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's NoFall, after 3 blocks of falling. Packet: every movement packet says you are on the ground. Anti: lifts you
 * 2 blocks right before you would land. Teleport: near the ground, sends you to the world's bottom (the End: 0 64 0)
 * so the server resets the fall. MLG: near the ground, places a water bucket under you. Grim: near the ground, sends
 * a full move a hair above you.
 */
@AutoService(Module.class)
public class NoFall extends Module {
    public enum Mode { Packet, Anti, Teleport, MLG, Grim }

    public final EnumSetting<Mode> mode = enm("Mode", "How the fall damage is avoided", Mode.Packet);
    public final NumberSetting groundDistance = num("GroundDistance", "Teleport and MLG: how near the ground", () -> mode.get() == Mode.Teleport || mode.get() == Mode.MLG, 1, 4, 2, 0.5, null, null).withSuffix("m");

    private boolean resending;

    public NoFall() {
        super("NoFall", "Prevents falling damage", Category.MOVEMENT);
        listen(PacketEvent.Send.class, this::onSend);
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || player.fallDistance <= 3) return;
        switch (mode.get()) {
            case Teleport -> {
                if (!groundWithin(player, groundDistance.getInt())) return;
                if (MC.level.dimension() == Level.END) send(player, new ServerboundMovePlayerPacket.Pos(0, 64, 0, false, false));
                else send(player, new ServerboundMovePlayerPacket.Pos(player.getX(), 0, player.getZ(), false, false));
                player.fallDistance = 0;
            }
            case MLG -> {
                if (!groundWithin(player, groundDistance.getInt())) return;
                boolean offhand = player.getOffhandItem().is(Items.WATER_BUCKET);
                int slot = -1;
                for (int i = 0; i < 9 && !offhand; i++) {
                    if (player.getInventory().getItem(i).is(Items.WATER_BUCKET)) {
                        slot = i;
                        break;
                    }
                }
                if (slot == -1 && !offhand) return;
                player.setXRot(90);
                if (!offhand) HotbarSwap.select(slot);
                InteractionHand hand = offhand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                MC.gameMode.useItem(player, hand);
                Swings.use(player, hand);
            }
            case Grim -> {
                if (player.onGround() || (player.isFallFlying() && player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA))) return;
                if (!groundWithin(player, 3)) return;
                send(player, new ServerboundMovePlayerPacket.PosRot(player.getX(), player.getY() + 1.0E-9, player.getZ(), player.getYRot(), player.getXRot(), false, false));
            }
            default -> {}
        }
    }

    private void onSend(PacketEvent.Send event) {
        LocalPlayer player = MC.player;
        if (resending || player == null || MC.level == null || !(event.packet() instanceof ServerboundMovePlayerPacket packet) || player.fallDistance <= 3) return;
        if (mode.get() == Mode.Packet) {
            if (player.isFallFlying()) return;
            event.setCancelled(true);
            boolean collision = packet.horizontalCollision();
            double x = packet.getX(player.getX());
            double y = packet.getY(player.getY());
            double z = packet.getZ(player.getZ());
            float yaw = packet.getYRot(player.getYRot());
            float pitch = packet.getXRot(player.getXRot());
            ServerboundMovePlayerPacket grounded;
            if (packet instanceof ServerboundMovePlayerPacket.PosRot) grounded = new ServerboundMovePlayerPacket.PosRot(x, y, z, yaw, pitch, true, collision);
            else if (packet instanceof ServerboundMovePlayerPacket.Pos) grounded = new ServerboundMovePlayerPacket.Pos(x, y, z, true, collision);
            else if (packet instanceof ServerboundMovePlayerPacket.Rot) grounded = new ServerboundMovePlayerPacket.Rot(yaw, pitch, true, collision);
            else grounded = new ServerboundMovePlayerPacket.StatusOnly(true, collision);
            send(player, grounded);
        } else if (mode.get() == Mode.Anti) {
            if (MC.level.noCollision(player.getBoundingBox().expandTowards(0, player.getDeltaMovement().y * 1.1, 0))) return;
            player.setPos(player.getX(), player.getY() + 2, player.getZ());
        }
    }

    private void send(LocalPlayer player, ServerboundMovePlayerPacket packet) {
        resending = true;
        try {
            player.connection.send(packet);
        } finally {
            resending = false;
        }
    }

    /** A block within {@code distance} under your feet or the box's bottom corners. */
    private static boolean groundWithin(LocalPlayer player, int distance) {
        AABB box = player.getBoundingBox();
        Set<BlockPos> feet = new HashSet<>(List.of(BlockPos.containing(box.maxX, box.minY, box.maxZ), BlockPos.containing(box.maxX, box.minY, box.minZ),
                BlockPos.containing(box.minX, box.minY, box.maxZ), BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(player.position())));
        for (int i = 0; i <= distance; i++) {
            for (BlockPos pos : feet) {
                if (!MC.level.getBlockState(pos.below(i)).isAir()) return true;
            }
        }
        return false;
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
