package vanita.client.impl.util.player;

import java.util.List;

/**
 * AutoRegear's next move toward the kit, worked out from plain stacks so it is tested without Minecraft. First the
 * inventory is arranged: an item lying outside its kit slot goes into it (the slot's item goes back where it came
 * from). Then the container fills the kit slots that are empty or short. Items no kit slot wants stay where they are.
 * Moves are menu slots of a container menu: the container's slots first, then the main inventory, then the hotbar.
 */
public final class RegearPlan {
    private static final int HOTBAR = 9;
    private static final int MAIN = 27;

    /** One stack: its kit key, what it stacks with (equal identities stack), how many and how many fit. */
    public record Stack(String key, int identity, int count, int max) {
        public static final Stack EMPTY = new Stack("", 0, 0, 0);

        boolean empty() {
            return count <= 0 || key.isEmpty();
        }

        boolean full() {
            return count >= max;
        }
    }

    /** Pick up {@code from}, put it down on {@code to}, and put back on {@code from} what is left on the cursor. */
    public record Move(int from, int to) {
    }

    private RegearPlan() {}

    /**
     * @param kit       the kit key of each inventory slot (0-8 the hotbar, 9-35 the main inventory), "" for none
     * @param inventory the 36 inventory stacks, by inventory slot
     * @param container the container's own stacks, by container slot
     * @return the next move, or null when the kit is as full as the container can make it
     */
    public static Move next(List<String> kit, Stack[] inventory, Stack[] container) {
        int size = container.length;
        for (int slot = 0; slot < kit.size(); slot++) {
            String key = kit.get(slot);
            Stack have = inventory[slot];
            if (key.isEmpty() || (have.key().equals(key) && have.full())) continue;
            boolean merge = have.key().equals(key);
            for (int other = 0; other < inventory.length; other++) {
                Stack stack = inventory[other];
                if (other == slot || stack.empty() || !stack.key().equals(key) || kit.get(other).equals(key)) continue;
                if (merge && stack.identity() != have.identity()) continue;
                return new Move(menuSlot(other, size), menuSlot(slot, size));
            }
        }
        for (int slot = 0; slot < kit.size(); slot++) {
            String key = kit.get(slot);
            Stack have = inventory[slot];
            if (key.isEmpty()) continue;
            boolean empty = have.empty();
            if (!empty && (!have.key().equals(key) || have.full())) continue;
            for (int c = 0; c < size; c++) {
                Stack stack = container[c];
                if (stack.empty() || !stack.key().equals(key)) continue;
                if (!empty && stack.identity() != have.identity()) continue;
                return new Move(c, menuSlot(slot, size));
            }
        }
        return null;
    }

    /** The container menu slot of inventory slot {@code slot}, after {@code size} container slots. */
    public static int menuSlot(int slot, int size) {
        return slot < HOTBAR ? size + MAIN + slot : size + slot - HOTBAR;
    }
}
