package vanita.client.impl.util.player;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OnePositionPerTickTest {

    private static ServerboundMovePlayerPacket posRot(float yaw) {
        return new ServerboundMovePlayerPacket.PosRot(1, 64, 2, yaw, 10f, true, false);
    }

    @BeforeEach
    void reset() {
        OnePositionPerTick.reset();
    }

    @Test
    void theFirstPositionOfATickGoesOutAsItIs() {
        ServerboundMovePlayerPacket first = posRot(5f);
        assertSame(first, OnePositionPerTick.filter(first, true));
    }

    @Test
    void aSecondPositionBecomesARotWithItsRotation() {
        OnePositionPerTick.filter(posRot(5f), true);
        Packet<?> out = OnePositionPerTick.filter(posRot(90f), true);
        ServerboundMovePlayerPacket rot = assertInstanceOf(ServerboundMovePlayerPacket.Rot.class, out);
        assertFalse(rot.hasPosition());
        assertEquals(90f, rot.getYRot(0f));
        assertEquals(10f, rot.getXRot(0f));
        assertTrue(rot.isOnGround());
    }

    @Test
    void aSecondPositionWithoutRotationIsDropped() {
        OnePositionPerTick.filter(posRot(5f), true);
        assertNull(OnePositionPerTick.filter(new ServerboundMovePlayerPacket.Pos(1, 64, 2, true, false), true));
    }

    @Test
    void theTickEndLetsTheNextPositionThrough() {
        OnePositionPerTick.filter(posRot(5f), true);
        OnePositionPerTick.filter(ServerboundClientTickEndPacket.INSTANCE, true);
        ServerboundMovePlayerPacket next = posRot(6f);
        assertSame(next, OnePositionPerTick.filter(next, true));
    }

    @Test
    void throughViaFabricPlusTheDuplicateStays() {
        OnePositionPerTick.filter(posRot(5f), false);
        ServerboundMovePlayerPacket duplicate = posRot(90f);
        assertSame(duplicate, OnePositionPerTick.filter(duplicate, false));
    }
}
