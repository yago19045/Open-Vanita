package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuraMathTest {

    private static final double EPS = 1e-6;

    @Test
    void boxDistanceIsToTheClosestPoint() {
        // Box from (2, 0, -0.3) to (2.6, 1.8, 0.3); the eye at the origin, 1.62 up.
        assertEquals(2.0, AuraMath.boxDistance(0, 1.62, 0, 2, 0, -0.3, 2.6, 1.8, 0.3), EPS);
        // Above the box: straight down to its top.
        assertEquals(1.0, AuraMath.boxDistance(2.3, 2.8, 0, 2, 0, -0.3, 2.6, 1.8, 0.3), EPS);
        // Off a corner: both axes count.
        assertEquals(5.0, AuraMath.boxDistance(-3, 1, -4, 0, 0, 0, 1, 2, 1), EPS);
        // Inside the box.
        assertEquals(0.0, AuraMath.boxDistance(0.5, 1, 0.5, 0, 0, 0, 1, 2, 1), EPS);
    }

    @Test
    void closestPointIsClampedIntoTheBox() {
        assertArrayEquals(new double[]{2, 1.62, 0}, AuraMath.closestPoint(0, 1.62, 0, 2, 0, -0.3, 2.6, 1.8, 0.3), EPS);
        // Eye above and off to the side: the top edge.
        assertArrayEquals(new double[]{2.6, 1.8, 0.3}, AuraMath.closestPoint(5, 5, 5, 2, 0, -0.3, 2.6, 1.8, 0.3), EPS);
        // Inside: the point itself.
        assertArrayEquals(new double[]{0.5, 1, 0.5}, AuraMath.closestPoint(0.5, 1, 0.5, 0, 0, 0, 1, 2, 1), EPS);
    }

    @Test
    void chargeFollowsTheAttackSpeedOfTheItemThatHits() {
        // A sword is 1.6 hits per second: 12.5 ticks for a full hit.
        assertEquals(0.5f, AuraMath.charge(6, 0.25f, 1.6), 1e-5f);
        assertEquals(1f, AuraMath.charge(12, 0.5f, 1.6), 1e-5f);
        assertTrue(AuraMath.charge(11, 0.5f, 1.6) < 1f);
        // An empty hand or a totem is 4 per second: full after 5 ticks, so its charge says nothing about the sword.
        assertEquals(1f, AuraMath.charge(5, 0f, 4.0), 1e-5f);
        // Clamped at both ends, and no speed means no charge.
        assertEquals(1f, AuraMath.charge(100, 0.5f, 1.6), 1e-5f);
        assertEquals(0f, AuraMath.charge(0, -4.5f, 1.6), 1e-5f);
        assertEquals(0f, AuraMath.charge(50, 0.5f, 0.0), 1e-5f);
    }

    @Test
    void swappedSpeedTradesTheHeldItemsBonusForTheOthers() {
        // Base 4, a totem adds nothing, a sword takes 2.4 off.
        assertEquals(1.6, AuraMath.swappedSpeed(4.0, 0.0, -2.4), EPS);
        // Holding an axe (-3.0) and swapping to a sword (-2.4).
        assertEquals(1.6, AuraMath.swappedSpeed(1.0, -3.0, -2.4), EPS);
    }

    @Test
    void yawDistanceTakesTheShortWayRound() {
        assertEquals(20f, AuraMath.yawDistance(170f, -170f), 1e-4f);
        assertEquals(90f, AuraMath.yawDistance(0f, 90f), 1e-4f);
        assertEquals(0f, AuraMath.yawDistance(720f, 0f), 1e-4f);
        assertEquals(180f, AuraMath.yawDistance(0f, 180f), 1e-4f);
    }

    @Test
    void tpsComesFromTheTimeBetweenTimePackets() {
        assertEquals(20.0, AuraMath.tps(1000), EPS);
        assertEquals(10.0, AuraMath.tps(2000), EPS);
        // A packet early never reads above 20; a bad interval reads as a healthy server.
        assertEquals(20.0, AuraMath.tps(500), EPS);
        assertEquals(20.0, AuraMath.tps(0), EPS);
    }
}
