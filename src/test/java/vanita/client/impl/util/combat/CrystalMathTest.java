package vanita.client.impl.util.combat;

import net.minecraft.world.Difficulty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrystalMathTest {
    @Test
    void breachTakesFromTheArmorsShare() {
        // Full netherite: 20 armor, 12 toughness, a 20 damage hit keeps 16/25 of the armor's share.
        assertEquals(7.2f, CrystalMath.afterArmor(20f, 20f, 12f, 0), 1e-4f);
        assertEquals(19.2f, CrystalMath.afterArmor(20f, 20f, 12f, 4), 1e-4f);
    }

    @Test
    void breachNeverHealsPastNoArmor() {
        assertEquals(10f, CrystalMath.afterArmor(10f, 2f, 0f, 4), 1e-4f);
    }

    private static final AABB PLAYER = new AABB(0.0, 0.0, 0.0, 0.6, 1.8, 0.6);

    @Test
    void fullExposureDamageFollowsTheDistance() {
        assertEquals(85f, CrystalMath.explosionDamage(0.0, 1.0), 1e-4f);
        assertEquals(32.5f, CrystalMath.explosionDamage(6.0, 1.0), 1e-4f);
        assertEquals(1f, CrystalMath.explosionDamage(12.0, 1.0), 1e-4f);
        assertEquals(0f, CrystalMath.explosionDamage(12.01, 1.0));
    }

    @Test
    void exposureScalesTheImpact() {
        assertEquals(32.5f, CrystalMath.explosionDamage(0.0, 0.5), 1e-4f);
        assertEquals(14.125f, CrystalMath.explosionDamage(6.0, 0.5), 1e-4f);
        assertEquals(1f, CrystalMath.explosionDamage(3.0, 0.0), 1e-4f);
    }

    @Test
    void difficultyScalesPlayerDamage() {
        assertEquals(0f, CrystalMath.scaleForDifficulty(10f, Difficulty.PEACEFUL));
        assertEquals(6f, CrystalMath.scaleForDifficulty(10f, Difficulty.EASY), 1e-6f);
        assertEquals(1f, CrystalMath.scaleForDifficulty(1f, Difficulty.EASY), 1e-6f);
        assertEquals(10f, CrystalMath.scaleForDifficulty(10f, Difficulty.NORMAL), 1e-6f);
        assertEquals(15f, CrystalMath.scaleForDifficulty(10f, Difficulty.HARD), 1e-6f);
    }

    @Test
    void fullNetheriteAbsorbsLessOfABiggerHit() {
        assertEquals(71.4f, CrystalMath.afterArmor(85f, 20f, 12f), 1e-3f);
        assertEquals(2.8f, CrystalMath.afterArmor(10f, 20f, 12f), 1e-4f);
        assertEquals(10f, CrystalMath.afterArmor(10f, 0f, 0f), 1e-6f);
    }

    @Test
    void protectionIsCappedAtTwenty() {
        assertEquals(2f, CrystalMath.afterProtection(10f, 20), 1e-5f);
        assertEquals(2f, CrystalMath.afterProtection(10f, 32), 1e-5f);
        assertEquals(6f, CrystalMath.afterProtection(10f, 10), 1e-5f);
        assertEquals(10f, CrystalMath.afterProtection(10f, 0), 1e-6f);
    }

    @Test
    void resistanceTakesAFifthPerLevel() {
        assertEquals(8f, CrystalMath.afterResistance(10f, 1), 1e-5f);
        assertEquals(6f, CrystalMath.afterResistance(10f, 2), 1e-5f);
        assertEquals(10f, CrystalMath.afterResistance(10f, 0), 1e-6f);
        assertEquals(0f, CrystalMath.afterResistance(10f, 5), 1e-6f);
        assertEquals(0f, CrystalMath.afterResistance(10f, 6), 1e-6f);
    }

    @Test
    void extrapolateStopsAtAWallOnOneAxisAndKeepsTheOther() {
        AABB moved = CrystalMath.extrapolate(PLAYER, new Vec3(0.3, 0.0, 0.3), 3, box -> box.maxX > 1.0);
        assertEquals(0.3, moved.minX, 1e-9);
        assertEquals(0.9, moved.maxX, 1e-9);
        assertEquals(0.9, moved.minZ, 1e-9);
        assertEquals(1.5, moved.maxZ, 1e-9);
    }

    @Test
    void extrapolateStopsFallingOnTheFloor() {
        AABB start = new AABB(0.0, 1.0, 0.0, 0.6, 2.8, 0.6);
        AABB moved = CrystalMath.extrapolate(start, new Vec3(0.0, -0.5, 0.0), 4, box -> box.minY < 0.0);
        assertEquals(0.0, moved.minY, 1e-9);
        assertEquals(1.8, moved.maxY, 1e-9);
    }

    @Test
    void zeroTicksKeepsTheBox() {
        assertEquals(PLAYER, CrystalMath.extrapolate(PLAYER, new Vec3(1.0, 1.0, 1.0), 0, box -> false));
    }

    @Test
    void samplePointsMatchGetSeenPercentsGridForAPlayer() {
        List<Vec3> points = CrystalMath.samplePoints(PLAYER);
        assertEquals(45, points.size());
        Vec3 first = points.get(0);
        assertEquals(1.0 / 22.0, first.x, 1e-9);
        assertEquals(0.0, first.y, 1e-9);
        assertEquals(1.0 / 22.0, first.z, 1e-9);
        for (Vec3 point : points) assertTrue(PLAYER.contains(point), point.toString());
    }
}
