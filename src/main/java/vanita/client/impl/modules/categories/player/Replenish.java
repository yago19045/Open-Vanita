package vanita.client.impl.modules.categories.player;

import vanita.client.impl.modules.categories.misc.MultiTask;
import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.InventoryActions;
import vanita.client.impl.util.player.ReplenishRules;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Tops up low hotbar stacks from the main inventory, one slot per action, with clicks Grim accepts. */
@AutoService(Module.class)
public class Replenish extends Module {
    public final NumberSetting percent = num("Percent", "Tops up a hotbar stack under this share of its max size", 1, 99, 50, 1, null, null).withSuffix("%");
    public final NumberSetting delay = num("Delay", "Ticks between top-ups", 0, 20, 2, 1, null, null);

    /** Ticks left before the next top-up. */
    private int wait;
    /** What each hotbar slot held last, for a slot a stack just ran out in: nothing else says what belongs there. */
    private final ItemStack[] remembered = new ItemStack[Inventory.SELECTION_SIZE];

    public Replenish() {
        super("Replenish", "Tops up the hotbar stacks from the inventory", Category.PLAYER);
    }

    @Override
    public void onEnable() {
        wait = 0;
        java.util.Arrays.fill(remembered, ItemStack.EMPTY);
    }

    /** Start of the tick: the first hotbar stack under Percent takes the largest matching stack of the inventory. */
    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.gameMode == null) return;
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
            ItemStack held = inventory.getItem(slot);
            // Only stackable items: a lone sword that breaks is not a stack to refill.
            if (!held.isEmpty()) remembered[slot] = held.getMaxStackSize() > 1 ? held.copyWithCount(1) : ItemStack.EMPTY;
        }
        // Items you move yourself in the inventory screen are not a stack that ran out.
        if (MC.gui.screen() != null) {
            java.util.Arrays.fill(remembered, ItemStack.EMPTY);
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        if (HotbarSwap.pending() || !InventoryActions.canClick(player, AntiCheat.grimInventory())) return;
        // Grim ends an eat on a click; elsewhere the top-up goes on while you eat and place crystals.
        if (AntiCheat.grimInventory() && MultiTask.itemUseRestricted()) return;
        for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
            ItemStack stack = inventory.getItem(slot);
            // A stack used up to nothing is refilled with what it held (crystals, gapples and pearls run out mid-fight).
            if (stack.isEmpty()) stack = remembered[slot] == null ? ItemStack.EMPTY : remembered[slot];
            boolean ranOut = inventory.getItem(slot).isEmpty();
            if (stack.isEmpty() || !(ranOut || ReplenishRules.needs(stack.getCount(), stack.getMaxStackSize(), percent.getInt()))) continue;
            int source = source(inventory, stack);
            if (source < 0) continue;
            if (InventoryActions.merge(player, source, slot, AntiCheat.grimInventory())) {
                wait = delay.getInt();
                if (ranOut) remembered[slot] = ItemStack.EMPTY;
            }
            return;
        }
    }

    /** The main inventory slot with the most of {@code stack}'s item and components; -1 for none. */
    private static int source(Inventory inventory, ItemStack stack) {
        int[] counts = new int[Inventory.INVENTORY_SIZE - Inventory.SELECTION_SIZE];
        for (int i = 0; i < counts.length; i++) {
            ItemStack other = inventory.getItem(Inventory.SELECTION_SIZE + i);
            counts[i] = ItemStack.isSameItemSameComponents(other, stack) ? other.getCount() : 0;
        }
        int best = ReplenishRules.source(counts);
        return best < 0 ? -1 : Inventory.SELECTION_SIZE + best;
    }
}
