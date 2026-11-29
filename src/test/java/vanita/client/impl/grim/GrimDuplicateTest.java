package vanita.client.impl.grim;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrimDuplicateTest {
    private static final ServerboundMovePlayerPacket MOVED = new ServerboundMovePlayerPacket.PosRot(4.5, 70.0, -8.25, 10f, 20f, true, false);

    @AfterEach
    void tearDown() {
        GrimDuplicate.reset();
    }

    @Test
    void notUsableAtStart() {
        assertFalse(GrimDuplicate.usable(false));
    }

    @Test
    void usableAfterAMovementPacket() {
        GrimDuplicate.onMovementSent(MOVED);
        assertTrue(GrimDuplicate.usable(false));
    }

    @Test
    void aTeleportBlocksItUntilTheNextMovementPacket() {
        GrimDuplicate.onMovementSent(MOVED);
        GrimDuplicate.onTeleport();
        assertFalse(GrimDuplicate.usable(false));
        GrimDuplicate.onMovementSent(MOVED);
        assertTrue(GrimDuplicate.usable(false));
    }

    @Test
    void neverForAPassenger() {
        GrimDuplicate.onMovementSent(MOVED);
        assertFalse(GrimDuplicate.usable(true));
    }

    @Test
    void resetBlocksIt() {
        GrimDuplicate.onMovementSent(MOVED);
        GrimDuplicate.reset();
        assertFalse(GrimDuplicate.usable(false));
    }

    @Test
    void thePacketCarriesTheValuesAndClampsThePitch() {
        ServerboundMovePlayerPacket.PosRot packet = GrimDuplicate.packet(1.5, 64.25, -3.75, 123.4f, 95f, true, false);
        assertEquals(1.5, packet.getX(0));
        assertEquals(64.25, packet.getY(0));
        assertEquals(-3.75, packet.getZ(0));
        assertEquals(123.4f, packet.getYRot(0f));
        assertEquals(90f, packet.getXRot(0f));
        assertTrue(packet.isOnGround());
        assertFalse(packet.horizontalCollision());
        assertTrue(packet.hasPosition());
        assertTrue(packet.hasRotation());

        ServerboundMovePlayerPacket.PosRot down = GrimDuplicate.packet(0, 0, 0, -10f, -95f, false, true);
        assertEquals(-90f, down.getXRot(0f));
        assertEquals(-10f, down.getYRot(0f));
        assertFalse(down.isOnGround());
        assertTrue(down.horizontalCollision());
    }

    @Test
    void theDuplicateRepeatsTheLastSentPacketNotLaterOnes() {
        GrimDuplicate.onMovementSent(MOVED);
        GrimDuplicate.onMovementSent(new ServerboundMovePlayerPacket.StatusOnly(false, true));
        ServerboundMovePlayerPacket.PosRot packet = GrimDuplicate.duplicate(30f, 40f);
        assertEquals(4.5, packet.getX(0));
        assertEquals(70.0, packet.getY(0));
        assertEquals(-8.25, packet.getZ(0));
        assertEquals(30f, packet.getYRot(0f));
        assertEquals(40f, packet.getXRot(0f));
        assertFalse(packet.isOnGround(), "onGround follows the last packet, as Grim compares it");
        assertTrue(packet.horizontalCollision());
    }

    @Test
    void aPacketWithoutPositionDoesNotClearATeleport() {
        GrimDuplicate.onMovementSent(MOVED);
        GrimDuplicate.onTeleport();
        GrimDuplicate.onMovementSent(new ServerboundMovePlayerPacket.Rot(1f, 2f, true, false));
        assertFalse(GrimDuplicate.usable(false));
    }
}
