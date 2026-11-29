package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's PortalGodMode: after going through a portal the teleport is never confirmed, so the server keeps you in the
 * invulnerable "arriving" state. Turning it off sends the held confirmation.
 */
@AutoService(Module.class)
public class PortalGodMode extends Module {
    private ServerboundAcceptTeleportationPacket held;

    public PortalGodMode() {
        super("PortalGodMode", "Makes you invulnerable after going through a portal", Category.MISC);
        listen(PacketEvent.Send.class, this::onSend);
    }

    @Override
    public void onDisable() {
        if (held != null && MC.player != null && MC.getConnection() != null) MC.getConnection().send(held);
        held = null;
    }

    private void onSend(PacketEvent.Send event) {
        if (event.packet() instanceof ServerboundAcceptTeleportationPacket accept) {
            held = accept;
            event.setCancelled(true);
        }
    }
}
