package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PearlFollowMathTest {

    @Test
    void zeroDistanceKeepsTheLanding() {
        assertArrayEquals(new double[]{10, 20}, PearlFollowMath.offset(10, 20, 0, 0, 0), 1e-9);
    }

    @Test
    void distanceMovesTheLandingTowardsYou() {
        assertArrayEquals(new double[]{7, 0}, PearlFollowMath.offset(10, 0, 0, 0, 3), 1e-9);
    }

    @Test
    void distanceNeverGoesPastYou() {
        assertArrayEquals(new double[]{0, 0}, PearlFollowMath.offset(2, 0, 0, 0, 5), 1e-9);
    }

    @Test
    void standingOnTheLandingLeavesItAlone() {
        assertArrayEquals(new double[]{4, 4}, PearlFollowMath.offset(4, 4, 4, 4, 3), 1e-9);
    }

    @Test
    void angleBetweenDirections() {
        assertEquals(0, PearlFollowMath.angle(0, 0, 1, 0, 0, 5), 1e-6);
        assertEquals(90, PearlFollowMath.angle(0, 0, 1, 1, 0, 0), 1e-6);
        assertEquals(180, PearlFollowMath.angle(0, 0, 1, 0, 0, -2), 1e-6);
    }

    @Test
    void noDirectionIsTheWorstAngle() {
        assertEquals(180, PearlFollowMath.angle(0, 0, 0, 1, 0, 0), 1e-6);
    }
}
