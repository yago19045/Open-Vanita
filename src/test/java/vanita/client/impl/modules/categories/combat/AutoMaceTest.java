package vanita.client.impl.modules.categories.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.util.player.MaceUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoMaceTest {
    @Test
    void behindSomeoneFacingSouthIsNorth() {
        // Yaw 0 faces +Z, so behind is -Z.
        Vec3 behind = AutoMace.behind(0f);
        assertEquals(0.0, behind.x, 1e-9);
        assertEquals(-AutoMace.SHIELD_OFFSET, behind.z, 1e-9);
    }

    @Test
    void behindSomeoneFacingWestIsEast() {
        // Yaw 90 faces -X, so behind is +X.
        Vec3 behind = AutoMace.behind(90f);
        assertEquals(AutoMace.SHIELD_OFFSET, behind.x, 1e-9);
        assertEquals(0.0, behind.z, 1e-9);
    }

    @Test
    void glideHoldsOnlyOnAFullDiveNearTheTarget() {
        double margin = AutoMace.CLOSE_MARGIN;
        assertTrue(AutoMace.holdsGlide(true, 6.0, 5.0, 3.0 + margin, 3.0, margin));
        assertFalse(AutoMace.holdsGlide(true, 6.0, 5.0, 3.1 + margin, 3.0, margin));
        assertFalse(AutoMace.holdsGlide(true, 4.9, 5.0, 2.0, 3.0, margin));
        assertFalse(AutoMace.holdsGlide(false, 20.0, 5.0, 2.0, 3.0, margin));
    }

    @Test
    void aDiveRunsOnPastTheTopUntilTheHit() {
        assertTrue(AutoMace.dives(false, false, false, true));
        // Below the top again, the AttackDelay not yet out: still diving.
        assertTrue(AutoMace.dives(true, false, false, false));
        assertFalse(AutoMace.dives(false, false, false, false));
        assertTrue(AutoMace.dives(false, false, true, false));
        assertFalse(AutoMace.dives(true, true, true, true));
    }

    @Test
    void eatingCountsAsUpThereNearTheClimbHeight() {
        assertTrue(AutoMace.highEnough(40.0, 40.0));
        assertTrue(AutoMace.highEnough(40.0 - AutoMace.EAT_SLACK, 40.0));
        assertFalse(AutoMace.highEnough(39.9 - AutoMace.EAT_SLACK, 40.0));
        assertFalse(AutoMace.highEnough(0.0, 40.0));
    }

    @Test
    void straightDownFirstThenEveryHeadingPerElevation() {
        var ways = AutoMace.approaches(0.0);
        assertEquals(1 + 8 * AutoMace.ELEVATIONS.length, ways.size());
        assertEquals(1.0, ways.getFirst().y, 1e-9);
        // The first slanted way leans toward the given heading (+X here) at the steepest elevation.
        assertEquals(Math.sin(Math.toRadians(AutoMace.ELEVATIONS[0])), ways.get(1).y, 1e-9);
        assertTrue(ways.get(1).x > 0.0);
        assertEquals(0.0, ways.get(1).z, 1e-9);
        for (Vec3 way : ways) assertEquals(1.0, way.length(), 1e-9);
    }

    @Test
    void strikeSpotSitsAtTheReachFromTheBox() {
        AABB box = new AABB(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3);
        Vec3 up = AutoMace.spot(box.getCenter(), box, new Vec3(0.0, 1.0, 0.0), 5.7);
        assertEquals(1.8 + 5.7, up.y, 0.11);
        Vec3 side = AutoMace.spot(box.getCenter(), box, AutoMace.approaches(0.0).get(17), 5.7);
        assertEquals(5.7, MaceUtil.reach(side, box), 0.11);
    }

    @Test
    void roomBeatsAHigherSqueezedFallAndHigherBeatsEarlier() {
        assertTrue(AutoMace.score(true, 5.0, 40.0, 30) > AutoMace.score(false, 40.0, 40.0, 1));
        assertTrue(AutoMace.score(true, 20.0, 40.0, 30) > AutoMace.score(true, 10.0, 40.0, 1));
        assertTrue(AutoMace.score(true, 40.0, 40.0, 2) > AutoMace.score(true, 60.0, 40.0, 3));
    }

    @Test
    void flatWaysHoldTheGlideLater() {
        assertEquals(AutoMace.CLOSE_MARGIN, AutoMace.closeMargin(1.0), 1e-9);
        assertTrue(AutoMace.closeMargin(0.5) < AutoMace.closeMargin(0.9));
        assertEquals(1.0, AutoMace.closeMargin(0.1), 1e-9);
    }

    @Test
    void stayFlat() {
        assertEquals(0.0, AutoMace.behind(37f).y, 0.0);
        assertEquals(AutoMace.SHIELD_OFFSET, AutoMace.behind(37f).length(), 1e-9);
    }
}
