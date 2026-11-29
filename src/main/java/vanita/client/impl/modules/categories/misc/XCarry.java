package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Mio's XCarry: the server never hears your inventory close, so the crafting grid keeps what you put in it. */
@AutoService(Module.class)
public class XCarry extends Module {
    public XCarry() {
        super("XCarry", "Lets you keep items in the crafting slots", Category.MISC);
        drawn.set(false);
        listen(PacketEvent.Send.class, this::onSend);
    }

    private void onSend(PacketEvent.Send event) {
        if (MC.player != null && event.packet() instanceof ServerboundContainerClosePacket close
                && close.getContainerId() == MC.player.inventoryMenu.containerId) {
            event.setCancelled(true);
        }
    }
}
