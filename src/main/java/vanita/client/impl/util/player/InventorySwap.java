package vanita.client.impl.util.player;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.impl.util.world.BlockPlacer;

/**
 * Taking an item from the main inventory (slots 9-35) instead of the hotbar. Only the Alt swap (the number-key click
 * in the inventory menu) can put such an item in the hand, so a slot found there always swaps with Alt, whatever mode
 * the module uses for the hotbar. Being a click, Grim flags it while sprinting (MultiActionsC), which InventoryActions
 * hides around each click; {@link #ready} holds the action while a click is not safe (sneaking, cursor, one a tick). Hotbar and offhand slots pass through unchanged.
 */
public final class InventorySwap {

    private InventorySwap() {}

    /** The slot is in the main inventory, past the hotbar. */
    public static boolean fromInventory(int slot) {
        return slot >= Inventory.getSelectionSize() && slot < Inventory.INVENTORY_SIZE;
    }

    /** Alt for a main inventory slot, else the module's {@code hotbarMode}. */
    public static SwapMode mode(int slot, SwapMode hotbarMode) {
        return fromInventory(slot) ? SwapMode.Alt : hotbarMode;
    }

    /** The swap for {@code slot} can happen now: always for the hotbar, for the inventory when a click is allowed. */
    public static boolean ready(LocalPlayer player, int slot) {
        return !fromInventory(slot) || InventoryActions.canClick(player, AntiCheat.grimInventory());
    }

    /**
     * {@link BlockPlacer#place} with {@code slot}'s item; a main inventory slot is Alt-swapped into the held slot for
     * the click and swapped back. Call only after {@link #ready}. True when the client placed it.
     */
    public static boolean place(LocalPlayer player, BlockPlacer.Placement placement, int slot) {
        if (!fromInventory(slot)) return BlockPlacer.place(player, placement, slot);
        boolean[] placed = {false};
        if (!HotbarSwap.run(SwapMode.Alt, slot,
                () -> placed[0] = BlockPlacer.place(player, placement, player.getInventory().getSelectedSlot()))) {
            return false;
        }
        return placed[0];
    }

    /** Where a missing item was looked for, for the module's message. */
    public static String where(boolean inventory) {
        return inventory ? "in the hotbar or inventory" : "in the hotbar";
    }
}
