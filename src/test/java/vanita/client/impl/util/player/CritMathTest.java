package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CritMathTest {

    @Test
    void strictPitchesStraddleThePitch() {
        float[] pitches = CritMath.strictPitches(10f);
        assertEquals(10f + CritMath.PITCH_STEP, pitches[0], 1e-6f);
        assertEquals(10f - CritMath.PITCH_STEP, pitches[1], 1e-6f);
        assertNotEquals(pitches[0], pitches[1]);
    }

    @Test
    void strictPitchesStayInsideTheLookRange() {
        float[] down = CritMath.strictPitches(90f);
        assertTrue(down[0] <= 90f && down[1] < down[0]);
        float[] up = CritMath.strictPitches(-90f);
        assertTrue(up[1] >= -90f && up[0] > up[1]);
    }

    @Test
    void hopsEndBackWhereTheyShould() {
        // Packet and the cobweb hop come back down to the feet; NCP stays up at the peak.
        assertEquals(0.0, CritMath.PACKET[CritMath.PACKET.length - 1]);
        assertEquals(0.0, CritMath.NCP_WEB[CritMath.NCP_WEB.length - 1]);
        assertTrue(CritMath.NCP[0] > 0 && CritMath.NCP[1] > CritMath.NCP[0]);
        assertTrue(CritMath.GRIM < 0);
    }

    @Test
    void onlyAHopLeftOffTheFeetNeedsTheLanding() {
        // The server keeps the last height sent: NCP and 2b2t end up in the air, Packet and the cobweb hop do not.
        assertTrue(CritMath.needsLanding(CritMath.NCP));
        assertTrue(CritMath.needsLanding(CritMath.STRICT));
        assertFalse(CritMath.needsLanding(CritMath.PACKET));
        assertFalse(CritMath.needsLanding(CritMath.NCP_WEB));
    }
}
