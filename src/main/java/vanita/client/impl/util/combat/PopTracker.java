package vanita.client.impl.util.combat;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.player.Player;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.PacketEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Totems each player has popped since their last death, whichever modules are on. Pops and deaths arrive as entity
 * events on the network thread and are counted on the client thread; a new level starts the counts over.
 */
public final class PopTracker {

    private static final Queue<ClientboundEntityEventPacket> PENDING = new ConcurrentLinkedQueue<>();
    /** Client thread only. */
    private static final Map<UUID, Integer> POPS = new HashMap<>();
    private static ClientLevel countedIn;

    private PopTracker() {}

    public static void init() {
        Events.on(PacketEvent.Receive.class, event -> {
            if (event.packet() instanceof ClientboundEntityEventPacket packet) {
                byte id = packet.getEventId();
                if (id == EntityEvent.PROTECTED_FROM_DEATH || id == EntityEvent.DEATH) PENDING.add(packet);
            }
        });
        ClientTickEvents.START_CLIENT_TICK.register(client -> drain());
    }

    /** Pops since {@code player} last died; 0 for one that never popped. Client thread. */
    public static int pops(Player player) {
        return POPS.getOrDefault(player.getUUID(), 0);
    }

    private static void drain() {
        ClientLevel level = MC.level;
        if (level != countedIn) {
            POPS.clear();
            countedIn = level;
        }
        if (level == null) {
            PENDING.clear();
            return;
        }
        for (ClientboundEntityEventPacket packet; (packet = PENDING.poll()) != null; ) {
            Entity entity = packet.getEntity(level);
            if (!(entity instanceof Player player)) continue;
            if (packet.getEventId() == EntityEvent.PROTECTED_FROM_DEATH) POPS.merge(player.getUUID(), 1, Integer::sum);
            else POPS.remove(player.getUUID());
        }
    }
}
