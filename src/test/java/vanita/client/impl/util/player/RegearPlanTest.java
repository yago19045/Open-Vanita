package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;
import vanita.client.impl.util.player.RegearPlan.Move;
import vanita.client.impl.util.player.RegearPlan.Stack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RegearPlanTest {
    private static final Stack TOTEM = new Stack("totem", 1, 1, 1);

    private static List<String> kit(Object... slotAndKey) {
        List<String> kit = new ArrayList<>(Collections.nCopies(36, ""));
        for (int i = 0; i < slotAndKey.length; i += 2) kit.set((Integer) slotAndKey[i], (String) slotAndKey[i + 1]);
        return kit;
    }

    private static Stack[] stacks(int size) {
        Stack[] stacks = new Stack[size];
        Arrays.fill(stacks, Stack.EMPTY);
        return stacks;
    }

    private static Stack crystals(int count) {
        return new Stack("crystal", 2, count, 64);
    }

    @Test
    void menuSlotsPutTheHotbarLast() {
        assertEquals(27 + 27, RegearPlan.menuSlot(0, 27));
        assertEquals(27 + 35, RegearPlan.menuSlot(8, 27));
        assertEquals(27, RegearPlan.menuSlot(9, 27));
        assertEquals(27 + 26, RegearPlan.menuSlot(35, 27));
    }

    @Test
    void fillsAnEmptyKitSlotFromTheContainer() {
        Stack[] container = stacks(27);
        container[5] = TOTEM;
        assertEquals(new Move(5, RegearPlan.menuSlot(0, 27)), RegearPlan.next(kit(0, "totem"), stacks(36), container));
    }

    @Test
    void topsUpAShortStackOnlyWithOneThatStacks() {
        Stack[] inventory = stacks(36);
        inventory[1] = crystals(10);
        Stack[] container = stacks(27);
        container[0] = new Stack("crystal", 99, 64, 64);
        container[3] = crystals(64);
        assertEquals(new Move(3, RegearPlan.menuSlot(1, 27)), RegearPlan.next(kit(1, "crystal"), inventory, container));
    }

    @Test
    void arrangesMisplacedItemsBeforeTakingFromTheContainer() {
        Stack[] inventory = stacks(36);
        inventory[20] = TOTEM;
        Stack[] container = stacks(27);
        container[0] = TOTEM;
        assertEquals(new Move(RegearPlan.menuSlot(20, 27), RegearPlan.menuSlot(0, 27)),
                RegearPlan.next(kit(0, "totem"), inventory, container));
    }

    @Test
    void neverTakesFromASlotThatAlreadyHoldsItsOwnKitItem() {
        Stack[] inventory = stacks(36);
        inventory[0] = TOTEM;
        assertNull(RegearPlan.next(kit(0, "totem", 1, "totem"), inventory, stacks(27)));
    }

    @Test
    void doneWhenFullOrNothingLeftToTake() {
        Stack[] inventory = stacks(36);
        inventory[0] = crystals(64);
        Stack[] container = stacks(27);
        container[0] = crystals(64);
        assertNull(RegearPlan.next(kit(0, "crystal"), inventory, container));
        assertNull(RegearPlan.next(kit(2, "totem"), inventory, container));
    }

    @Test
    void leavesASlotHoldingAnotherItemAlone() {
        Stack[] inventory = stacks(36);
        inventory[0] = new Stack("sword", 3, 1, 1);
        Stack[] container = stacks(27);
        container[0] = TOTEM;
        assertNull(RegearPlan.next(kit(0, "totem"), inventory, container));
    }
}
