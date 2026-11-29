package vanita.client.impl.modules.categories.player;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HotbarTest {
    private static List<Set<String>> layout(String... perSlot) {
        List<Set<String>> out = new ArrayList<>();
        for (int i = 0; i < 9; i++) out.add(i < perSlot.length && perSlot[i] != null ? Set.of(perSlot[i]) : Set.of());
        return out;
    }

    private static String[] held() {
        return new String[36];
    }

    @Test
    void aLaidOutHotbarNeedsNoMove() {
        String[] held = held();
        held[0] = "sword";
        held[1] = "crystal";
        assertNull(Hotbar.nextMove(held, layout("sword", "crystal")));
    }

    @Test
    void anOutOfPlaceHotbarItemComesFirst() {
        String[] held = held();
        held[0] = "crystal";
        held[1] = "sword";
        held[20] = "sword";
        assertArrayEquals(new int[]{1, 0}, Hotbar.nextMove(held, layout("sword", "crystal")));
    }

    @Test
    void theMainInventoryFillsAMissingItem() {
        String[] held = held();
        held[0] = "dirt";
        held[25] = "sword";
        assertArrayEquals(new int[]{25, 0}, Hotbar.nextMove(held, layout("sword")));
    }

    @Test
    void aSlotHoldingItsOwnItemIsNeverTakenFrom() {
        String[] held = held();
        held[1] = "sword";
        // Slot 1 wants the sword too and already has it: nothing to take for slot 0.
        assertNull(Hotbar.nextMove(held, layout("sword", "sword")));
    }

    @Test
    void emptyLayoutSlotsAreLeftAlone() {
        String[] held = held();
        held[4] = "dirt";
        assertNull(Hotbar.nextMove(held, layout()));
    }
}
