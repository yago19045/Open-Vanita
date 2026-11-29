package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's AntiHunger: the server never hears that you sprint, and while you stay on the ground your moves say you are
 * in the air, so neither sprinting nor jumping costs food.
 */
@AutoService(Module.class)
public class AntiHunger extends Module {
    private boolean wasOnGround;

    public AntiHunger() {
        super("AntiHunger", "Stops you from losing hunger", Category.MISC);
        listen(PacketEvent.Send.class, this::onSend);
    }

    @Override
    public void onEnable() {
        wasOnGround = false;
        if (MC.player != null && MC.getConnection() != null) {
            MC.getConnection().send(new ServerboundPlayerCommandPacket(MC.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
        }
    }

    private void onSend(PacketEvent.Send event) {
        LocalPlayer player = MC.player;
        if (player == null) return;
        if (event.packet() instanceof ServerboundPlayerCommandPacket command
                && (command.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING
                || command.getAction() == ServerboundPlayerCommandPacket.Action.STOP_SPRINTING)) {
            event.setCancelled(true);
            return;
        }
        if (!(event.packet() instanceof ServerboundMovePlayerPacket move)) return;
        boolean onGround = player.onGround();
        // The copy says off the ground, so it comes back through here untouched.
        if (wasOnGround && onGround && move.isOnGround() && move.hasPosition()) {
            event.setCancelled(true);
            boolean collision = move.horizontalCollision();
            double x = move.getX(player.getX());
            double y = move.getY(player.getY());
            double z = move.getZ(player.getZ());
            if (move.hasRotation()) {
                player.connection.send(new ServerboundMovePlayerPacket.PosRot(x, y, z, move.getYRot(player.getYRot()), move.getXRot(player.getXRot()), false, collision));
            } else {
                player.connection.send(new ServerboundMovePlayerPacket.Pos(x, y, z, false, collision));
            }
        }
        wasOnGround = onGround;
    }
}
