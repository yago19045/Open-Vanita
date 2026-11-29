package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.MoveEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's AntiVoid: falling with nothing below you down to the void, within Height of the world's bottom, either
 * stops the fall (Cancel), throws you up (Teleport), or, as Disa's AntiVoid (Packet), holds you in the air by
 * dropping the fall from your move and telling the server you are on the ground.
 */
@AutoService(Module.class)
public class AntiVoid extends Module {
    public enum Mode { Teleport, Cancel, Packet }

    public final EnumSetting<Mode> mode = enm("Mode", "Stop the fall, throw you up, or hold you in the air with a ground packet", Mode.Cancel);
    public final NumberSetting height = num("Height", "How far above the world's bottom it acts", 1, 100, 30, 1, null, null).withSuffix("m");
    public final BooleanSetting forceGround = bool("ForceGround", "Cancel: also says you are on the ground", () -> mode.get() == Mode.Cancel, false);

    public AntiVoid() {
        super("AntiVoid", "Prevents you from falling into the void", Category.MOVEMENT);
        drawn.set(false);
        listen(MoveEvent.class, this::onMove);
    }

    /** Packet: the move keeps its horizontal part only, and the server hears you are standing where you are. */
    private void onMove(MoveEvent event) {
        LocalPlayer player = MC.player;
        if (mode.get() != Mode.Packet || player == null || MC.getConnection() == null || !falling(player)) return;
        event.setY(0);
        MC.getConnection().send(new ServerboundMovePlayerPacket.Pos(player.getX(), player.getY(), player.getZ(), true, player.horizontalCollision));
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || mode.get() == Mode.Packet || !falling(player)) return;
        if (mode.get() == Mode.Teleport) {
            player.setDeltaMovement(0, 10, 0);
        } else {
            Vec3 motion = player.getDeltaMovement();
            player.setDeltaMovement(motion.x, 0, motion.z);
            if (forceGround.get()) player.setOnGround(true);
        }
    }

    /** Falling with nothing below you down to the void, within Height of the world's bottom. */
    private boolean falling(LocalPlayer player) {
        if (MC.level == null || player.onGround() || player.fallDistance <= 0) return false;
        if (player.getY() > MC.level.getMinY() + height.getInt()) return false;
        Vec3 bottom = new Vec3(player.getX(), MC.level.getMinY() - 1, player.getZ());
        HitResult hit = MC.level.clip(new ClipContext(player.position(), bottom, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS;
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
