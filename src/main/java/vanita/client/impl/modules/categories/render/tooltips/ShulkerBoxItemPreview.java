package vanita.client.impl.modules.categories.render.tooltips;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;

import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;

public record ShulkerBoxItemPreview(ItemStack containerStack, ItemStack previewStack) {
    public static ShulkerBoxItemPreview create(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        Item containerItem = stack.getItem();
        if (!(containerItem instanceof BlockItem blockItem) || !(blockItem.getBlock() instanceof ShulkerBoxBlock)) {
            return null;
        }

        ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
        if (contents == null) {
            return null;
        }

        Map<Item, Integer> occupiedSlotCounts = new HashMap<>();
        for (ItemStack containedStack : contents.itemCopies().toList()) {
            if (!containedStack.isEmpty()) {
                Item containedItem = containedStack.getItem();
                occupiedSlotCounts.put(containedItem, occupiedSlotCounts.getOrDefault(containedItem, 0) + 1);
            }
        }

        if (occupiedSlotCounts.isEmpty()) {
            return null;
        }

        Entry<Item, Integer> selectedEntry = occupiedSlotCounts.entrySet().stream()
                .max(Entry.comparingByValue())
                .orElse(null);
        if (selectedEntry == null) {
            return null;
        }

        return new ShulkerBoxItemPreview(stack, selectedEntry.getKey().getDefaultInstance());
    }
}
