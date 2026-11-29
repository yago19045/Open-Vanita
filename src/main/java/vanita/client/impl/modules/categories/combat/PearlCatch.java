package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.combat.PearlPath;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Stops an enemy's ender pearl: as soon as one flies, obsidian goes into its path, far enough ahead that the block is
 * on the server before the pearl gets there. The pearl lands on that block instead of where it was thrown.
 */
@AutoService(Module.class)
public class PearlCatch extends PlaceModule {
    /** A pearl further than this cannot reach your range within the ticks looked ahead. */
    private static final double PEARL_RANGE = 48.0;
    private static final int LOOK_AHEAD_TICKS = 30;

    public final NumberSetting range = num("Range", "How far the block may go", 1.0, 6.0, 5.0, 0.5, null, null).withSuffix("m");
    public final NumberSetting lead = num("Lead", "Ticks ahead of the pearl, on top of your ping", 0, 5, 1, 1, null, null);

    public PearlCatch() {
        super("PearlCatch", "Blocks enemy ender pearls with obsidian", Category.COMBAT, false);
        hide(autoDisable, jump, chorus, pearl, rubberBand);
        ownSettingsFirst();
        listen(PacketEvent.Receive.class, this::onPacket);
    }

    /** A pearl moves too fast to wait for the next tick. */
    private void onPacket(PacketEvent.Receive event) {
        if (event.packet() instanceof ClientboundAddEntityPacket spawn && spawn.getType() == EntityTypes.ENDER_PEARL) placeSoon();
    }

    /** One block stops the pearl; the other spots are for when that one cannot be placed. */
    @Override
    protected int spotLimit() {
        return 1;
    }

    @Override
    protected boolean active(LocalPlayer player) {
        return !pearls(player).isEmpty();
    }

    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        List<ThrownEnderpearl> pearls = pearls(player);
        if (pearls.isEmpty()) return Collections.emptyList();
        Level level = player.level();
        int skip = pingTicks(player) + lead.getInt();
        List<BlockPos> spots = new ArrayList<>();
        for (ThrownEnderpearl thrown : pearls) {
            for (BlockPos pos : PearlPath.blocks(thrown.position(), thrown.getDeltaMovement(), skip, LOOK_AHEAD_TICKS,
                    block -> !level.getBlockState(block).getCollisionShape(level, block).isEmpty(),
                    block -> level.getFluidState(block).is(FluidTags.WATER))) {
                if (player.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) <= range.getDouble()) spots.add(pos);
            }
        }
        return spots;
    }

    private static List<ThrownEnderpearl> pearls(LocalPlayer player) {
        return player.level().getEntitiesOfClass(ThrownEnderpearl.class, player.getBoundingBox().inflate(PEARL_RANGE),
                thrown -> thrown.isAlive() && thrown.getOwner() instanceof Player owner && enemy(player, owner));
    }

    /** How many ticks ahead the pearl is by the time a block placed now is on the server. */
    private static int pingTicks(LocalPlayer player) {
        PlayerInfo info = MC.getConnection() == null ? null : MC.getConnection().getPlayerInfo(player.getUUID());
        return info == null ? 0 : (info.getLatency() + 49) / 50;
    }
}
