package vanita.client.impl.management.kits;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class KitListTest {
    private static List<String> slots(String first) {
        List<String> slots = new ArrayList<>(Collections.nCopies(KitList.SLOTS, ""));
        slots.set(0, first);
        return slots;
    }

    @Test
    void putReplacesAKitOfTheSameNameWithoutCase() {
        KitList list = new KitList();
        assertTrue(list.put("PvP", slots("a")));
        assertTrue(list.put("pvp", slots("b")));
        assertEquals(List.of("pvp"), list.names());
        assertEquals("b", list.get("PVP").orElseThrow().get(0));
        assertFalse(list.put(" ", slots("a")));
        assertFalse(list.put("x", List.of("a")));
    }

    @Test
    void renameAndDeleteFollowTheActiveKit() {
        KitList list = new KitList();
        list.put("A", slots("a"));
        list.put("B", slots("b"));
        assertTrue(list.setActive("a"));
        assertFalse(list.rename("A", "b"));
        assertTrue(list.rename("A", "C"));
        assertEquals(List.of("C", "B"), list.names());
        assertEquals(Optional.of("C"), list.active());
        assertTrue(list.remove("c"));
        assertEquals(Optional.empty(), list.active());
        assertFalse(list.remove("c"));
    }

    @Test
    void jsonRoundTrips() {
        KitList list = new KitList();
        list.put("Main", slots("minecraft:totem_of_undying"));
        list.setActive("Main");
        KitList back = KitList.fromJson(list.toJson());
        assertEquals(Optional.of("Main"), back.active());
        assertEquals(list.activeSlots(), back.activeSlots());
    }
}
