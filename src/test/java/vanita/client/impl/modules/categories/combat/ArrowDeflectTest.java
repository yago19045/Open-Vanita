package vanita.client.impl.modules.categories.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArrowDeflectTest {
    /** A player standing in the middle of block 0,64,0. */
    private static final AABB OWNER = new AABB(0.2, 64, 0.2, 0.8, 65.8, 0.8);
    /** A crystal on the block beside the owner's feet. */
    private static final Vec3 BESIDE = new Vec3(2.5, 64.0, 0.5);

    @Test
    void anArrowShotStraightUpComesBackOnItsShooter() {
        ArrowDeflect.Flight up = new ArrowDeflect.Flight(new Vec3(0.5, 65.5, 0.5), new Vec3(0.0, 2.0, 0.0));
        assertTrue(ArrowDeflect.ticksToHit(up, OWNER) > 20);
    }

    @Test
    void anArrowFlyingAwayMissesItsShooter() {
        ArrowDeflect.Flight away = new ArrowDeflect.Flight(new Vec3(0.5, 65.5, 0.5), new Vec3(1.0, 1.0, 0.0));
        assertEquals(-1, ArrowDeflect.ticksToHit(away, OWNER));
    }

    @Test
    void theBlastPushesAwayFromItsCentreAndNothingOutOfReach() {
        Vec3 push = ArrowDeflect.push(new Vec3(0, 64, 0), new Vec3(0, 70, 0));
        assertEquals(0.0, push.x, 1e-9);
        assertEquals(0.5, push.y, 1e-9);
        assertEquals(Vec3.ZERO, ArrowDeflect.push(new Vec3(0, 64, 0), new Vec3(0, 77, 0)));
    }

    @Test
    void aBlastBesideTheShooterPushesASlowFallingArrowOffThem() {
        ArrowDeflect.Flight apex = new ArrowDeflect.Flight(new Vec3(0.5, 70.0, 0.5), new Vec3(0.0, -0.2, 0.0));
        assertTrue(ArrowDeflect.ticksToHit(apex, OWNER) > 0);
        assertTrue(ArrowDeflect.deflects(apex, OWNER, BESIDE, 2));
    }

    @Test
    void noDeflectWhenTheArrowLandsBeforeTheBlast() {
        ArrowDeflect.Flight close = new ArrowDeflect.Flight(new Vec3(0.5, 67.0, 0.5), new Vec3(0.0, -1.0, 0.0));
        assertFalse(ArrowDeflect.deflects(close, OWNER, BESIDE, 5));
    }
}
