package vanita.client.impl.modules.categories.player;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vanita.client.impl.util.world.StrictFaces;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpeedmineMathTest {

    @Test
    void breakProgressIsSpeedOverHardnessOverThirty() {
        // Diamond pickaxe (8) on obsidian (50): 8 / 50 / 30.
        assertEquals(8.0 / 50.0 / 30.0, SpeedmineMath.breakProgress(50f, 8.0, 0, -1, -1, false, true, false), 1e-12);
        // Efficiency 5 adds 26; only when the tool is faster than the hand.
        assertEquals(34.0 / 50.0 / 30.0, SpeedmineMath.breakProgress(50f, 8.0, 5, -1, -1, false, true, false), 1e-12);
        assertEquals(1.0 / 50.0 / 30.0, SpeedmineMath.breakProgress(50f, 1.0, 5, -1, -1, false, true, false), 1e-12);
    }

    @Test
    void breakProgressAppliesEffectsWaterAirAndTheWrongTool() {
        double base = 8.0 / 50.0 / 30.0;
        // Haste II (amplifier 1): x1.4.
        assertEquals(8.0 * (1f + 2 * 0.2f) / 50.0 / 30.0, SpeedmineMath.breakProgress(50f, 8.0, 0, 1, -1, false, true, false), 1e-12);
        // Mining Fatigue I (amplifier 0): x0.3; IV and up: x0.00081.
        assertEquals(8.0 * 0.3f / 50.0 / 30.0, SpeedmineMath.breakProgress(50f, 8.0, 0, -1, 0, false, true, false), 1e-12);
        assertEquals(8.0 * 0.00081f / 50.0 / 30.0, SpeedmineMath.breakProgress(50f, 8.0, 0, -1, 7, false, true, false), 1e-12);
        // Under water without Aqua Affinity and off the ground: /5 each.
        assertEquals(base / 25.0, SpeedmineMath.breakProgress(50f, 8.0, 0, -1, -1, true, false, false), 1e-12);
        // A block that needs a tool, mined with the wrong one: /100 instead of /30.
        assertEquals(8.0 / 50.0 / 100.0, SpeedmineMath.breakProgress(50f, 8.0, 0, -1, -1, false, true, true), 1e-12);
    }

    @Test
    void unbreakableBlocksMakeNoProgressAndInstantOnesBreakAtOnce() {
        assertEquals(0.0, SpeedmineMath.breakProgress(-1f, 8.0, 0, -1, -1, false, true, false));
        assertTrue(SpeedmineMath.breakProgress(0f, 1.0, 0, -1, -1, false, true, false) >= 1.0);
    }

    @Test
    void rebreakDelayIsFifteenPingsWithAFloorScaledByTheTickRate() {
        // Low ping: the 750 ms floor.
        assertEquals(750L, SpeedmineMath.rebreakDelayMs(20, 1f, 0f));
        // 100 ms: 30 ticks of 50 ms.
        assertEquals(1500L, SpeedmineMath.rebreakDelayMs(100, 1f, 0f));
        // Half the tick rate: twice as long.
        assertEquals(1500L, SpeedmineMath.rebreakDelayMs(20, 0.5f, 0f));
        // InstantDelay is added to the milliseconds as it is (seconds counted as milliseconds).
        assertEquals(751L, SpeedmineMath.rebreakDelayMs(20, 1f, 1.5f));
    }

    @Test
    void distanceToBoundsIsZeroInsideAndToTheNearestFaceOutside() {
        AABB box = new AABB(new BlockPos(0, 0, 0));
        assertEquals(0.0, SpeedmineMath.distanceToBounds(new Vec3(0.5, 0.5, 0.5), box), 1e-12);
        assertEquals(2.0, SpeedmineMath.distanceToBounds(new Vec3(3, 0.5, 0.5), box), 1e-12);
    }

    @Test
    void syncedRangeUsesTheNearestBodySample() {
        AABB box = new AABB(new BlockPos(0, 0, 3));
        // Feet at y 0, two blocks short of the block on z: the 0.4 sample is level with the block, 2 from its face.
        assertEquals(2.0, SpeedmineMath.bodyDistance(new Vec3(0.5, 0, 1.0), 1.0, box), 1e-6);
    }

    @Test
    void progressColorIsRedUntilEightyPercentThenTurnsGreen() {
        assertArrayEquals(new float[]{0.8f, 0f, 0f}, SpeedmineMath.progressRgb(0.5f), 1e-6f);
        assertArrayEquals(new float[]{0.8f, 0f, 0f}, SpeedmineMath.progressRgb(0.8f), 1e-6f);
        assertArrayEquals(new float[]{0f, 0.8f, 0f}, SpeedmineMath.progressRgb(1f), 1e-6f);
        float[] mid = SpeedmineMath.progressRgb(0.9f);
        assertEquals(0.3f, mid[0], 1e-5f);
        assertEquals(0.4f, mid[1], 1e-5f);
    }

    @Test
    void limitHoldsTheRotationBackUntilTheProgressReachesIt() {
        // Limit 1 (Off): always rotates.
        assertTrue(SpeedmineMath.rotates(1f, 0f, 1f, false, false, false));
        assertFalse(SpeedmineMath.rotates(0.9f, 0.5f, 1f, false, false, false));
        assertTrue(SpeedmineMath.rotates(0.9f, 0.9f, 1f, false, false, false));
        // The fraction is progress over Damage.
        assertTrue(SpeedmineMath.rotates(0.9f, 0.72f, 0.8f, false, false, false));
        // AutoSwap None with HoldingBest: not while another slot holds the best tool.
        assertFalse(SpeedmineMath.rotates(0.9f, 1f, 1f, true, true, false));
        assertTrue(SpeedmineMath.rotates(0.9f, 1f, 1f, true, true, true));
    }

    @Test
    void strictFacesKeepTheFacesTowardTheEye() {
        BlockPos pos = new BlockPos(0, 64, 0);
        // Eye level with the block, two blocks east: only the east face is left of the sides; the eye is above y 64.
        List<Direction> faces = SpeedmineMath.strictFaces(pos, new Vec3(2.5, 64.6, 0.5), new Vec3(2.5, 63, 0.5), 1.0,
                StrictFaces.Mode.Off, d -> false, 320);
        assertEquals(List.of(Direction.EAST, Direction.UP), faces);
        // Below the block: the bottom face first.
        faces = SpeedmineMath.strictFaces(pos, new Vec3(0.5, 60, 0.5), new Vec3(0.5, 58.4, 0.5), 1.0,
                StrictFaces.Mode.Off, d -> false, 320);
        assertEquals(List.of(Direction.DOWN), faces);
    }

    @Test
    void ncpDropsFacesCoveredBySolidBlocks() {
        BlockPos pos = new BlockPos(0, 64, 0);
        List<Direction> faces = SpeedmineMath.strictFaces(pos, new Vec3(2.5, 66, 0.5), new Vec3(2.5, 64.4, 0.5), 1.0,
                StrictFaces.Mode.NCP, d -> d == Direction.UP, 320);
        assertEquals(List.of(Direction.EAST), faces);
    }

    @Test
    void fastestSlotPrefersTheSelectedSlotOnATie() {
        double[] speeds = new double[36];
        java.util.Arrays.fill(speeds, 1.0);
        assertEquals(3, Speedmine.fastestSlot(i -> speeds[i], 3, false));
        speeds[5] = 8.0;
        assertEquals(5, Speedmine.fastestSlot(i -> speeds[i], 3, false));
        // The main inventory only with inventory.
        speeds[20] = 9.0;
        assertEquals(5, Speedmine.fastestSlot(i -> speeds[i], 3, false));
        assertEquals(20, Speedmine.fastestSlot(i -> speeds[i], 3, true));
        // Skipped slots never win.
        speeds[20] = Double.NEGATIVE_INFINITY;
        assertEquals(5, Speedmine.fastestSlot(i -> speeds[i], 3, true));
    }
}
