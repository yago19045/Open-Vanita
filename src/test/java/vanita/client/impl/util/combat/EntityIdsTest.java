package vanita.client.impl.util.combat;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntityIdsTest {

    /** An interact packet, at a point on the entity or not (26.3 has one interact packet for both). */
    private static ServerboundInteractPacket interaction(int entityId, boolean at) {
        return new ServerboundInteractPacket(entityId, InteractionHand.MAIN_HAND, at ? new Vec3(0.5, 1.0, 0.5) : Vec3.ZERO, false);
    }

    @Test
    void attackPacketIsAnAttackOnTheId() {
        ServerboundAttackPacket packet = EntityIds.attackPacket(1337);
        assertTrue(EntityIds.isAttackPacket(packet));
        assertEquals(1337, packet.entityId());
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ServerboundAttackPacket.STREAM_CODEC.encode(buf, packet);
            assertEquals(1337, buf.readVarInt());
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }

    @Test
    void interactionsAreNotAttacks() {
        assertFalse(EntityIds.isAttackPacket(interaction(7, false)));
        assertFalse(EntityIds.isAttackPacket(interaction(7, true)));
    }

    @Test
    void keepsTheHighestId() {
        EntityIds ids = new EntityIds();
        assertFalse(ids.known());
        ids.seen(5);
        ids.seen(9);
        ids.seen(3);
        assertTrue(ids.known());
        assertEquals(9, ids.highest());
    }

    @Test
    void nextSkipsTheOwnId() {
        EntityIds ids = new EntityIds();
        ids.seen(9);
        assertArrayEquals(new int[]{10, 12, 13}, ids.next(3, 11));
        assertArrayEquals(new int[]{10}, ids.next(1, 42));
    }

    @Test
    void nothingIsPredictedUntilAnIdIsKnown() {
        EntityIds ids = new EntityIds();
        assertArrayEquals(new int[0], ids.next(2, 1));
        ids.seen(-1337);
        assertFalse(ids.known());
        ids.seen(4);
        assertArrayEquals(new int[0], ids.next(0, 1));
        ids.reset();
        assertFalse(ids.known());
        assertArrayEquals(new int[0], ids.next(2, 1));
    }

    @Test
    void predictsOnlyWhenNothingRiskyIsPending() {
        for (int mask = 0; mask < 8; mask++) {
            boolean risky = (mask & 1) != 0;
            boolean lethal = (mask & 2) != 0;
            boolean drops = (mask & 4) != 0;
            assertEquals(mask == 0, EntityIds.safeToPredict(risky, lethal, drops), "mask " + mask);
        }
    }
}
