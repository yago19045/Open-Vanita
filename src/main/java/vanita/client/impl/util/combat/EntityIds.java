package vanita.client.impl.util.combat;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;

/**
 * The highest entity ID the client has seen, to guess the ID the server gives the next crystal. The server's counter is
 * shared by every dimension, so a guess can miss; a missed ID is ignored by the server unless it lands on an entity
 * whose hit kicks, which AntiKick guards. Client-only entities (FakePlayer) have negative IDs and are skipped. Pure;
 * client thread. Also the attack-packet helpers: 26.3 sends an attack as its own {@link ServerboundAttackPacket}.
 */
public final class EntityIds {
    private int highest;
    private boolean known;

    public void seen(int id) {
        if (id < 0) return;
        if (!known || id > highest) highest = id;
        known = true;
    }

    /** A new level: nothing is known until an entity is seen again. */
    public void reset() {
        highest = 0;
        known = false;
    }

    public boolean known() {
        return known;
    }

    public int highest() {
        return highest;
    }

    /** The {@code count} IDs after the highest, in order, never {@code selfId}; empty until an ID is known. */
    public int[] next(int count, int selfId) {
        if (!known || count <= 0) return new int[0];
        int[] ids = new int[count];
        int id = highest;
        for (int i = 0; i < count; i++) {
            id++;
            if (id == selfId) id++;
            ids[i] = id;
        }
        return ids;
    }

    /**
     * AntiKick: a prediction is safe only with no item, orb, bottle or arrow near you, no kill of a target without a
     * totem (its drops take the next IDs), and no drops of an earlier hit still on their way.
     */
    public static boolean safeToPredict(boolean riskyNearby, boolean lethalWithoutTotem, boolean dropsPending) {
        return !riskyNearby && !lethalWithoutTotem && !dropsPending;
    }

    /**
     * The packet is an attack (an interact packet never is in 26.3). Renamed from 1.21.11's isAttack(interact) so a
     * caller still testing an interact packet fails to compile instead of always being false.
     */
    public static boolean isAttackPacket(Packet<?> packet) {
        return packet instanceof ServerboundAttackPacket;
    }

    /**
     * The attack on {@code entityId}, the packet {@code MultiPlayerGameMode.attack} sends, for an ID with no entity on
     * the client (a predicted crystal). 26.3's attack carries only the ID: the shift state travels in the player input.
     */
    public static ServerboundAttackPacket attackPacket(int entityId) {
        return new ServerboundAttackPacket(entityId);
    }
}
