package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.chat.ChatUtil;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * AutoBait: baits the enemy by rushing out of a hole and then forcing an anticheat rollback/setback
 * back into the safe hole.
 */
@AutoService(Module.class)
public class AutoBait extends Module {

    public enum Mode { Rubberband, Setback, Blink }

    public final EnumSetting<Mode> mode = enm("Mode", "Rollback method for anticheats.", Mode.Rubberband);
    public final NumberSetting maxDistance = num("MaxDistance", "Maximum distance to rush before rollback", 0.5, 8.0, 3.5, 0.1).withSuffix("b");
    public final NumberSetting maxTicks = num("MaxTicks", "Maximum ticks to rush before rollback", 5, 80, 20, 1).withSuffix("t");
    public final BooleanSetting holeOnly = bool("HoleOnly", "Only activate if starting from a safe hole", true);
    public final BooleanSetting onDamage = bool("OnDamage", "Rollback immediately upon taking damage", true);
    public final BooleanSetting autoDisable = bool("AutoDisable", "Automatically disable after rollback", true);

    private Vec3 holePos;
    private int rushTicks;
    private boolean activeBait;

    public AutoBait() {
        super("AutoBait", "Rushes out of hole to bait enemies and rolls back inside", Category.COMBAT);
        listen(PacketEvent.Receive.class, this::onReceive);
    }

    @Override
    public void onEnable() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) {
            disable();
            return;
        }

        BlockPos playerPos = player.blockPosition();
        if (holeOnly.get() && !isSafeHole(playerPos)) {
            ChatUtil.sendError("AutoBait: You are not in a safe hole!");
            disable();
            return;
        }

        holePos = new Vec3(playerPos.getX() + 0.5, player.getY(), playerPos.getZ() + 0.5);
        rushTicks = 0;
        activeBait = true;
    }

    @Override
    public void onDisable() {
        activeBait = false;
        holePos = null;
        rushTicks = 0;
    }

    private void onReceive(PacketEvent.Receive event) {
        if (!activeBait || !onDamage.get()) return;
        if (event.packet() instanceof ClientboundEntityEventPacket packet) {
            if (MC.player != null && packet.getEntity(MC.level) == MC.player) {
                // Hurt or totem pop
                if (packet.getEventId() == 2 || packet.getEventId() == 35) {
                    rollback("damage taken");
                }
            }
        }
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || !activeBait || holePos == null) return;

        rushTicks++;
        double dist = player.position().distanceTo(holePos);

        if (dist >= maxDistance.getDouble()) {
            rollback("max distance reached (" + String.format("%.1f", dist) + "b)");
            return;
        }

        if (rushTicks >= maxTicks.getInt()) {
            rollback("max ticks reached (" + rushTicks + "t)");
        }
    }

    public void rollback(String reason) {
        LocalPlayer player = MC.player;
        if (player == null || MC.getConnection() == null || holePos == null) return;

        switch (mode.get()) {
            case Rubberband -> {
                // Sends large distance move packet causing anticheat setback
                MC.getConnection().send(new ServerboundMovePlayerPacket.Pos(
                        holePos.x, holePos.y, holePos.z, true, false
                ));
                player.setPos(holePos.x, holePos.y, holePos.z);
                player.setDeltaMovement(0, 0, 0);
            }
            case Setback -> {
                // Illegal motion packets triggering Grim / NCP setback
                MC.getConnection().send(new ServerboundMovePlayerPacket.Pos(
                        holePos.x, holePos.y + 1337.0, holePos.z, false, false
                ));
                player.setPos(holePos.x, holePos.y, holePos.z);
                player.setDeltaMovement(0, 0, 0);
            }
            case Blink -> {
                player.setPos(holePos.x, holePos.y, holePos.z);
                player.setDeltaMovement(0, 0, 0);
                MC.getConnection().send(new ServerboundMovePlayerPacket.Pos(
                        holePos.x, holePos.y, holePos.z, true, false
                ));
            }
        }

        ChatUtil.sendInfo("autobait", "Bait successful! Rolled back to hole (" + reason + ")");

        if (autoDisable.get()) {
            disable();
        } else {
            activeBait = false;
        }
    }

    public static boolean isSafeHole(BlockPos pos) {
        if (MC.level == null) return false;
        BlockPos[] sides = {pos.north(), pos.south(), pos.east(), pos.west(), pos.below()};
        for (BlockPos side : sides) {
            BlockState state = MC.level.getBlockState(side);
            if (!state.is(Blocks.OBSIDIAN) && !state.is(Blocks.BEDROCK) && !state.is(Blocks.CRYING_OBSIDIAN) && !state.is(Blocks.RESPAWN_ANCHOR)) {
                return false;
            }
        }
        return true;
    }

    public Vec3 getHolePos() {
        return holePos;
    }
}
