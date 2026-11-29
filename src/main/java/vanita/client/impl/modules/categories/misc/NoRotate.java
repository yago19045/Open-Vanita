package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's NoRotate: a server teleport moves you but leaves your view where it was (MixinClientPacketListener), and a
 * server rotation is ignored. InBlocks also holds your moves back while you stand still inside a block, so the server
 * does not push you out of it.
 */
@AutoService(Module.class)
public class NoRotate extends Module {
    public final BooleanSetting inBlocks = bool("InBlocks", "Sends no moves while you stand still inside a block", false);
    public final BooleanSetting stopInWebs = bool("StopInWebs", "Not inside cobwebs", false).in(inBlocks);

    public NoRotate() {
        super("NoRotate", "Ignores the rotations the server sets for you", Category.MISC);
        listen(PacketEvent.Send.class, this::onSend);
    }

    /** MixinClientPacketListener: keep your rotation through a teleport or a server rotation. */
    public static boolean keepsRotation() {
        NoRotate module = Manager.MODULE.get(NoRotate.class);
        LocalPlayer player = MC.player;
        if (module == null || !module.isEnabled() || player == null || MC.hasSingleplayerServer()) return false;
        // The join teleport and ladders keep their rotation.
        return player.tickCount > 5 && !player.onClimbable();
    }

    private void onSend(PacketEvent.Send event) {
        LocalPlayer player = MC.player;
        if (!inBlocks.get() || player == null || MC.level == null || !(event.packet() instanceof ServerboundMovePlayerPacket)) return;
        if (player.onClimbable() || player.position().distanceToSqr(player.xo, player.yo, player.zo) > 0) return;
        BlockPos feet = player.blockPosition();
        BlockState state = MC.level.getBlockState(feet);
        if (state.getBlock() instanceof FallingBlock || (stopInWebs.get() && state.getBlock() instanceof WebBlock)) return;
        VoxelShape shape = state.getCollisionShape(MC.level, feet);
        if (shape.isEmpty()) return;
        AABB bounds = shape.bounds();
        if (player.getY() - Math.floor(player.getY()) >= bounds.maxY) return;
        if (bounds.move(feet).intersects(player.getBoundingBox().inflate(-1.0E-4))) event.setCancelled(true);
    }
}
