package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MaceMathTest {
    @Test
    void theFirstThreeBlocksGiveFourEach() {
        assertEquals(18f, MaceMath.smashDamage(3f, 0));
    }

    @Test
    void blocksFourToEightGiveTwoEach() {
        assertEquals(28f, MaceMath.smashDamage(8f, 0));
    }

    @Test
    void blocksPastEightGiveOneEach() {
        assertEquals(30f, MaceMath.smashDamage(10f, 0));
    }

    @Test
    void partOfABlockCountsForNothing() {
        assertEquals(MaceMath.smashDamage(3f, 0), MaceMath.smashDamage(3.9f, 0));
    }

    @Test
    void densityAddsHalfItsLevelPerBlock() {
        assertEquals(30f + 5f * 0.5f * 10f, MaceMath.smashDamage(10f, 5));
    }

    @Test
    void aNegativeFallIsNoFall() {
        assertEquals(6f, MaceMath.smashDamage(-2f, 3));
    }

}
