package vanita.client.impl.modules.categories.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SelfFillTest {
    @Test
    void theFakeJumpIsVanillasArc() {
        // Vanilla jump: velocity 0.42, then (v - 0.08) * 0.98 each tick.
        double y = 0.0;
        double velocity = 0.41999998688698;
        double[] arc = new double[SelfFill.JUMP.length];
        for (int tick = 0; tick < arc.length; tick++) {
            y += velocity;
            arc[tick] = y;
            velocity = (velocity - 0.08) * 0.98;
        }
        assertArrayEquals(arc, SelfFill.JUMP, 1.0E-6);
    }

    @Test
    void aBlockThreeUpCutsTheLastJumpPacket() {
        assertEquals(5, SelfFill.jumpSteps(true));
        assertEquals(4, SelfFill.jumpSteps(false));
    }

    @Test
    void theLagBackGoesUpLikeFutureNeverDown() {
        assertArrayEquals(new double[] {1.315, 2.485}, SelfFill.LAG_BACK, 1.0E-9);
        for (double up : SelfFill.LAG_BACK) org.junit.jupiter.api.Assertions.assertTrue(up > 0);
    }
}
