package vanita.client.impl.modules.categories.movement;

import java.util.List;

/**
 * OpenHachimi NoSlow's Grim tick rules for an item in use, by the ticks it has been used. Grim50: free on the odd
 * ticks after the first. Grim95: the main hand is also free on the even ticks, where its item is swapped out of the
 * hand around the movement packet; the offhand too with OffhandSwap, else only on the odd ones.
 */
final class NoSlowGrim {
    private NoSlowGrim() {
    }

    static boolean fifty(int useTicks) {
        return useTicks > 1 && useTicks % 2 != 0;
    }

    /** Grim95: the item goes out of the hand for this tick's movement packet. */
    static boolean swapTick(int useTicks, boolean offhand, boolean offhandSwap) {
        return (!offhand || offhandSwap) && useTicks >= 2 && useTicks % 2 == 0;
    }

    /** Grim95: the use does not slow this tick (the empty slot and the open screen are checked apart). */
    static boolean ninetyFive(int useTicks, boolean offhand, boolean offhandSwap) {
        if (useTicks < 2) return false;
        return !offhand || offhandSwap || useTicks % 2 != 0;
    }

    /**
     * Grim95: the first empty slot of the player's menu the item may go to, a crafting cell (1-4) or the inventory,
     * hotbar and offhand (9 and up), never the result (0) or armour (5-8); -1 when none.
     */
    static int emptySlot(List<Boolean> empty) {
        for (int id = 0; id < empty.size(); id++) {
            if (((id > 0 && id < 5) || id > 8) && empty.get(id)) return id;
        }
        return -1;
    }
}
