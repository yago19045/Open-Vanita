package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's Jesus. Solid: water is a solid floor for you (MixinLiquidBlock) unless you sneak, and in water you float up
 * by Ascending; Strict bobs your sent height over water so it looks like swimming. Dolphin: you float up in water.
 */
@AutoService(Module.class)
public class Jesus extends Module {
    public enum Mode { Solid, Dolphin }

    private static final double[] BOB = {0.08232659236482401, 0.13927999979019162, 0.1654239999427795, 0.11427136035293574, 0.04194693730418576, 0.01236341326161235};
    private static final VoxelShape FLOOR = Shapes.box(0, 0, 0, 1, 0.98, 1);

    public final EnumSetting<Mode> mode = enm("Mode", "Walk on water, or float up in it", Mode.Solid);
    public final BooleanSetting strict = bool("Strict", "Solid: bobs your height over water", () -> mode.get() == Mode.Solid, false);
    public final NumberSetting ascending = num("Ascending", "Solid: how fast you float up in water", () -> mode.get() == Mode.Solid, 0.1, 1, 1, 0.05, null, null);

    private int bob;
    private boolean resending;

    public Jesus() {
        super("Jesus", "Allows you to walk on water", Category.MOVEMENT);
        listen(PacketEvent.Send.class, this::onSend);
    }

    @Override
    public void onToggle() {
        bob = 0;
    }

    private static boolean canJesus(LocalPlayer player) {
        return player != null && !player.isPassenger() && !player.input.keyPresses.shift();
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (!canJesus(player) || !player.isInWater()) return;
        player.setDeltaMovement(player.getDeltaMovement().add(0, mode.get() == Mode.Dolphin ? 0.0399 : 0.08 * ascending.getDouble(), 0));
    }

    /** MixinLiquidBlock: the shape water has for the local player, or null for vanilla's. */
    public static VoxelShape waterShape(BlockState state) {
        Jesus module = Manager.MODULE.get(Jesus.class);
        LocalPlayer player = MC.player;
        if (module == null || !module.isEnabled() || module.mode.get() != Mode.Solid || !canJesus(player) || player.isInWater()) return null;
        return state.is(Blocks.WATER) ? FLOOR : null;
    }

    private void onSend(PacketEvent.Send event) {
        LocalPlayer player = MC.player;
        if (resending || mode.get() != Mode.Solid || !strict.get() || !canJesus(player) || MC.level == null) return;
        if (!(event.packet() instanceof ServerboundMovePlayerPacket packet)) return;
        if (!MC.level.getBlockState(BlockPos.containing(player.position().subtract(0, 0.01, 0))).is(Blocks.WATER)) return;
        event.setCancelled(true);
        double y = packet.getY(player.getY()) + BOB[bob];
        bob = (bob + 1) % BOB.length;
        boolean collision = packet.horizontalCollision();
        double x = packet.getX(player.getX());
        double z = packet.getZ(player.getZ());
        ServerboundMovePlayerPacket changed;
        if (packet.hasPosition() && packet.hasRotation()) {
            changed = new ServerboundMovePlayerPacket.PosRot(x, y, z, packet.getYRot(0), packet.getXRot(0), false, collision);
        } else if (packet.hasPosition()) {
            changed = new ServerboundMovePlayerPacket.Pos(x, y, z, false, collision);
        } else if (packet.hasRotation()) {
            changed = new ServerboundMovePlayerPacket.Rot(packet.getYRot(0), packet.getXRot(0), false, collision);
        } else {
            changed = new ServerboundMovePlayerPacket.StatusOnly(false, collision);
        }
        resending = true;
        try {
            player.connection.send(changed);
        } finally {
            resending = false;
        }
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
