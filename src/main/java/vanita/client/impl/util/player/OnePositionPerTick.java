package vanita.client.impl.util.player;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * A 26.3 server takes one movement packet with a position between two ClientTickEnds and kicks on a second ("Invalid
 * move player packet received"). The duplicate PosRot that turns the aim for Grim is such a second one: it is only
 * safe through ViaFabricPlus at 1.20.4, which has no ClientTickEnd. On the integrated server, and on any server
 * without ViaFabricPlus, a second one becomes a Rot that keeps its rotation (or is dropped when it has none).
 */
public final class OnePositionPerTick {
    private static boolean sent;

    private OnePositionPerTick() {}

    /** MixinConnection: the packet to send instead of {@code packet}, null to send nothing. */
    public static Packet<?> filter(Packet<?> packet) {
        return filter(packet, packet instanceof ServerboundMovePlayerPacket && applies());
    }

    static Packet<?> filter(Packet<?> packet, boolean applies) {
        if (packet instanceof ServerboundClientTickEndPacket) {
            sent = false;
            return packet;
        }
        if (!(packet instanceof ServerboundMovePlayerPacket move) || !move.hasPosition()) return packet;
        if (!sent || !applies) {
            sent = true;
            return packet;
        }
        if (!move.hasRotation()) return null;
        return new ServerboundMovePlayerPacket.Rot(move.getYRot(0f), move.getXRot(0f), move.isOnGround(), move.horizontalCollision());
    }

    /** The server counts ClientTickEnds: singleplayer, or no ViaFabricPlus to turn the protocol back to 1.20.4. */
    private static boolean applies() {
        return MC.isLocalServer() || !FabricLoader.getInstance().isModLoaded("viafabricplus");
    }

    static void reset() {
        sent = false;
    }
}
