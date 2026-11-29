package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryActionsTest {

    @Test
    void menuSlotPutsTheHotbarOnTheUseRow() {
        assertEquals(36, InventoryActions.menuSlot(0));
        assertEquals(44, InventoryActions.menuSlot(8));
        assertEquals(9, InventoryActions.menuSlot(9));
        assertEquals(35, InventoryActions.menuSlot(35));
    }

    @Test
    void onGrimAClickWhileTheServerHasYouSprintingIsWrappedInAStopAndAStart() {
        assertTrue(InventoryActions.sprintWrap(true, true));
        assertFalse(InventoryActions.sprintWrap(true, false), "not sprinting: nothing to hide");
        assertFalse(InventoryActions.sprintWrap(false, true), "off Grim the click goes as it is");
    }

    @Test
    void onGrimOnlySneakingHoldsAClickBackNotWalking() {
        assertTrue(InventoryActions.grimClickOk(false));
        assertFalse(InventoryActions.grimClickOk(true));
    }

    @Test
    void aStuckCursorGoesBackToItsArmorSlotThenAStackItJoinsThenAnEmptySlot() {
        boolean[] empty = new boolean[46];
        boolean[] merges = new boolean[46];
        assertEquals(-1, InventoryActions.returnSlot(empty, merges, -1));
        empty[40] = true;
        assertEquals(40, InventoryActions.returnSlot(empty, merges, -1));
        empty[12] = true;
        assertEquals(12, InventoryActions.returnSlot(empty, merges, -1), "the main inventory before the hotbar");
        merges[38] = true;
        assertEquals(38, InventoryActions.returnSlot(empty, merges, -1), "a stack it joins before an empty slot");
        empty[6] = true;
        assertEquals(6, InventoryActions.returnSlot(empty, merges, 6), "an elytra goes back on");
        empty[0] = true;
        merges[1] = true;
        empty[45] = false;
        assertEquals(38, InventoryActions.returnSlot(empty, merges, -1), "never the crafting grid or its result");
    }

    @Test
    void theCursorIsOnlyEmptiedAfterTheServersOwnFixHadTimeToArrive() {
        long ms = 1_000_000L;
        assertFalse(InventoryActions.stuck(0, 149 * ms, 0));
        assertTrue(InventoryActions.stuck(0, 150 * ms, 0));
        assertFalse(InventoryActions.stuck(0, 300 * ms, 200), "a 200 ms ping waits 350 ms");
        assertTrue(InventoryActions.stuck(0, 350 * ms, 200));
    }
}
