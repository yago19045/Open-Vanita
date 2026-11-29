package vanita.client.impl.util.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MiningMathTest {
    private static final float OBSIDIAN = 50f;
    private static final float DIAMOND = 8f;

    @Test
    void efficiencyFiveDiamondPickaxeBreaksObsidianIn45Ticks() {
        float perTick = MiningMath.progressPerTick(DIAMOND, 5, 0, 0, 1f, true, 1f, OBSIDIAN, true);
        assertEquals(34f / 50f / 30f, perTick, 1e-7f);
        assertEquals(45, MiningMath.ticksToBreak(perTick, 1f));
    }

    @Test
    void theEfficiencyBonusStopsAtTheAttributeMaximum() {
        assertEquals((8f + 962f) / 50f / 30f, MiningMath.progressPerTick(DIAMOND, 31, 0, 0, 1f, true, 1f, OBSIDIAN, true), 1e-6f);
        assertEquals((8f + 1024f) / 50f / 30f, MiningMath.progressPerTick(DIAMOND, 32, 0, 0, 1f, true, 1f, OBSIDIAN, true), 1e-6f);
        assertEquals((8f + 1024f) / 50f / 30f, MiningMath.progressPerTick(DIAMOND, 255, 0, 0, 1f, true, 1f, OBSIDIAN, true), 1e-6f);
    }

    @Test
    void hasteTwoIsFortyPercentFaster() {
        float perTick = MiningMath.progressPerTick(DIAMOND, 5, 2, 0, 1f, true, 1f, OBSIDIAN, true);
        assertEquals(34f * 1.4f / 50f / 30f, perTick, 1e-7f);
        assertEquals(32, MiningMath.ticksToBreak(perTick, 1f));
    }

    @Test
    void underwaterWithoutAquaAffinityIsFiveTimesSlower() {
        float perTick = MiningMath.progressPerTick(DIAMOND, 5, 0, 0, 0.2f, true, 1f, OBSIDIAN, true);
        assertEquals(221, MiningMath.ticksToBreak(perTick, 1f));
    }

    @Test
    void airborneIsFiveTimesSlower() {
        float perTick = MiningMath.progressPerTick(DIAMOND, 5, 0, 0, 1f, false, 1f, OBSIDIAN, true);
        assertEquals(221, MiningMath.ticksToBreak(perTick, 1f));
    }

    @Test
    void theHandIsTheWrongToolAndIgnoresEfficiency() {
        float perTick = MiningMath.progressPerTick(1f, 5, 0, 0, 1f, true, 1f, OBSIDIAN, false);
        assertEquals(1f / 50f / 100f, perTick, 1e-9f);
        assertEquals(5000, MiningMath.ticksToBreak(perTick, 1f));
    }

    @Test
    void miningFatigueFollowsTheVanillaTable() {
        float none = MiningMath.progressPerTick(DIAMOND, 0, 0, 0, 1f, true, 1f, OBSIDIAN, true);
        assertEquals(none * 0.3f, MiningMath.progressPerTick(DIAMOND, 0, 0, 1, 1f, true, 1f, OBSIDIAN, true), 1e-9f);
        assertEquals(none * 0.09f, MiningMath.progressPerTick(DIAMOND, 0, 0, 2, 1f, true, 1f, OBSIDIAN, true), 1e-9f);
        assertEquals(none * 0.0027f, MiningMath.progressPerTick(DIAMOND, 0, 0, 3, 1f, true, 1f, OBSIDIAN, true), 1e-10f);
        assertEquals(none * 8.1E-4f, MiningMath.progressPerTick(DIAMOND, 0, 0, 4, 1f, true, 1f, OBSIDIAN, true), 1e-10f);
    }

    @Test
    void theBreakSpeedAttributeMultiplies() {
        float normal = MiningMath.progressPerTick(DIAMOND, 5, 0, 0, 1f, true, 1f, OBSIDIAN, true);
        assertEquals(normal * 2f, MiningMath.progressPerTick(DIAMOND, 5, 0, 0, 1f, true, 2f, OBSIDIAN, true), 1e-7f);
    }

    @Test
    void hardnessZeroBreaksInOneTickAndMinusOneNever() {
        float instant = MiningMath.progressPerTick(1f, 0, 0, 0, 1f, true, 1f, 0f, true);
        assertEquals(Float.POSITIVE_INFINITY, instant);
        assertEquals(1, MiningMath.ticksToBreak(instant, 1f));

        float never = MiningMath.progressPerTick(DIAMOND, 5, 2, 0, 1f, true, 1f, -1f, true);
        assertEquals(0f, never);
        assertEquals(Integer.MAX_VALUE, MiningMath.ticksToBreak(never, 1f));
    }

    @Test
    void nothingLeftIsZeroTicks() {
        assertEquals(0, MiningMath.ticksToBreak(0.1f, 0f));
        assertEquals(0, MiningMath.ticksToBreak(0.1f, -0.2f));
    }

    @Test
    void ticksLeftWaitsForTheServerGate() {
        float ground = MiningMath.progressPerTick(DIAMOND, 5, 0, 0, 1f, true, 1f, OBSIDIAN, true);
        float airborne = MiningMath.progressPerTick(DIAMOND, 5, 0, 0, 1f, false, 1f, OBSIDIAN, true);
        assertEquals(45, MiningMath.ticksLeft(ground, 0f, 1f, 0));
        // Mid-jump the progress is nearly there, but the server counts from START at the slow rate.
        assertEquals(181, MiningMath.ticksLeft(airborne, 0.9f, 1f, 40));
        // After a foreign START the progress stays, the server's count does not.
        assertEquals(45, MiningMath.ticksLeft(ground, 0.99f, 1f, 0));
        assertEquals(0, MiningMath.ticksLeft(ground, 1f, 1f, 45));
        assertEquals(Integer.MAX_VALUE, MiningMath.ticksLeft(0f, 0.5f, 1f, 10));
    }
}
