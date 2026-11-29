package vanita.client.impl.modules.categories.movement;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NoSlowGrimTest {
    @Test
    void grim50IsFreeOnlyOnTheOddTicksAfterTheFirst() {
        assertFalse(NoSlowGrim.fifty(0));
        assertFalse(NoSlowGrim.fifty(1));
        assertFalse(NoSlowGrim.fifty(2));
        assertTrue(NoSlowGrim.fifty(3));
        assertFalse(NoSlowGrim.fifty(4));
        assertTrue(NoSlowGrim.fifty(5));
    }

    @Test
    void grim95SwapsTheMainHandOutOnTheEvenTicks() {
        assertFalse(NoSlowGrim.swapTick(1, false, false));
        assertTrue(NoSlowGrim.swapTick(2, false, false));
        assertFalse(NoSlowGrim.swapTick(3, false, false));
        assertTrue(NoSlowGrim.swapTick(4, false, false));
        assertFalse(NoSlowGrim.swapTick(4, true, false), "the offhand is not swapped without OffhandSwap");
    }

    @Test
    void offhandSwapSwapsAndFreesTheOffhandOnTheEvenTicksToo() {
        assertTrue(NoSlowGrim.swapTick(4, true, true));
        assertFalse(NoSlowGrim.swapTick(3, true, true));
        assertFalse(NoSlowGrim.swapTick(1, true, true));
        assertTrue(NoSlowGrim.ninetyFive(2, true, true));
        assertTrue(NoSlowGrim.ninetyFive(3, true, true));
        assertFalse(NoSlowGrim.ninetyFive(1, true, true));
    }

    @Test
    void grim95FreesTheMainHandFromTheSecondTickAndTheOffhandOnlyOnOddTicks() {
        assertFalse(NoSlowGrim.ninetyFive(1, false, false));
        assertTrue(NoSlowGrim.ninetyFive(2, false, false));
        assertTrue(NoSlowGrim.ninetyFive(3, false, false));
        assertFalse(NoSlowGrim.ninetyFive(2, true, false));
        assertTrue(NoSlowGrim.ninetyFive(3, true, false));
    }

    @Test
    void theEmptySlotIsACraftingCellOrTheInventoryNeverTheResultOrArmour() {
        // Menu ids: 0 result, 1-4 crafting, 5-8 armour, 9-35 inventory, 36-44 hotbar, 45 offhand.
        boolean[] empty = new boolean[46];
        empty[0] = true;
        empty[6] = true;
        assertEquals(-1, NoSlowGrim.emptySlot(List.of(toBoxed(empty))));
        empty[20] = true;
        assertEquals(20, NoSlowGrim.emptySlot(List.of(toBoxed(empty))));
        empty[3] = true;
        assertEquals(3, NoSlowGrim.emptySlot(List.of(toBoxed(empty))));
    }

    private static Boolean[] toBoxed(boolean[] values) {
        Boolean[] out = new Boolean[values.length];
        for (int i = 0; i < values.length; i++) out[i] = values[i];
        return out;
    }
}
