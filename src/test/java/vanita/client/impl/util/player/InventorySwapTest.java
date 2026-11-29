package vanita.client.impl.util.player;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.impl.util.world.BlockPlacer;

import java.util.List;
import java.util.function.IntFunction;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventorySwapTest {

    private static final Predicate<ItemStack> OBSIDIAN = stack -> stack.is(Items.OBSIDIAN);
    private static final Predicate<ItemStack> ENDER_CHEST = stack -> stack.is(Items.ENDER_CHEST);
    private static final List<Predicate<ItemStack>> OBSIDIAN_THEN_CHEST = List.of(OBSIDIAN, ENDER_CHEST);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Item components are bound when a world's registries load; a stack needs them, so bind none.
        Holder.Reference<Item> obsidian = Items.OBSIDIAN.builtInRegistryHolder();
        if (!obsidian.areComponentsBound()) obsidian.bindComponents(DataComponentMap.EMPTY);
        Holder.Reference<Item> chest = Items.ENDER_CHEST.builtInRegistryHolder();
        if (!chest.areComponentsBound()) chest.bindComponents(DataComponentMap.EMPTY);
    }

    /** Obsidian in {@code obsidian}, an ender chest in {@code chest}, everything else empty. */
    private static IntFunction<ItemStack> obsidianAndChest(int obsidian, int chest) {
        return i -> i == obsidian ? new ItemStack(Items.OBSIDIAN) : i == chest ? new ItemStack(Items.ENDER_CHEST) : ItemStack.EMPTY;
    }

    /** Obsidian in the given inventory slots, everything else empty. */
    private static IntFunction<ItemStack> obsidianIn(int... slots) {
        return i -> {
            for (int slot : slots) {
                if (slot == i) return new ItemStack(Items.OBSIDIAN);
            }
            return ItemStack.EMPTY;
        };
    }

    @Test
    void mainInventoryIsSearchedOnlyWhenAllowed() {
        assertEquals(BlockPlacer.NONE, BlockPlacer.findIn(ItemStack.EMPTY, 0, obsidianIn(20), OBSIDIAN, false));
        assertEquals(20, BlockPlacer.findIn(ItemStack.EMPTY, 0, obsidianIn(20), OBSIDIAN, true));
    }

    @Test
    void hotbarComesBeforeTheMainInventory() {
        assertEquals(3, BlockPlacer.findIn(ItemStack.EMPTY, 0, obsidianIn(3, 20), OBSIDIAN, true));
    }

    @Test
    void offhandComesFirst() {
        assertEquals(BlockPlacer.OFFHAND,
                BlockPlacer.findIn(new ItemStack(Items.OBSIDIAN), 0, obsidianIn(3, 20), OBSIDIAN, true));
    }

    @Test
    void heldSlotComesBeforeTheRestOfTheHotbar() {
        assertEquals(5, BlockPlacer.findIn(ItemStack.EMPTY, 5, obsidianIn(2, 5), OBSIDIAN, false));
    }

    @Test
    void aFallbackBlockInTheHotbarBeatsThePreferredOneInTheInventory() {
        assertEquals(3, BlockPlacer.findFirstIn(ItemStack.EMPTY, 0, obsidianAndChest(20, 3), OBSIDIAN_THEN_CHEST, true));
    }

    @Test
    void thePreferredBlockWinsWithinTheSameArea() {
        assertEquals(5, BlockPlacer.findFirstIn(ItemStack.EMPTY, 0, obsidianAndChest(5, 2), OBSIDIAN_THEN_CHEST, true));
        assertEquals(30, BlockPlacer.findFirstIn(ItemStack.EMPTY, 0, obsidianAndChest(30, 12), OBSIDIAN_THEN_CHEST, true));
    }

    @Test
    void theInventoryIsSearchedForEveryBlockOnlyWhenAllowed() {
        assertEquals(12, BlockPlacer.findFirstIn(ItemStack.EMPTY, 0, obsidianAndChest(-5, 12), OBSIDIAN_THEN_CHEST, true));
        assertEquals(BlockPlacer.NONE,
                BlockPlacer.findFirstIn(ItemStack.EMPTY, 0, obsidianAndChest(20, 12), OBSIDIAN_THEN_CHEST, false));
    }

    @Test
    void fromInventoryIsTheMainInventoryOnly() {
        assertFalse(InventorySwap.fromInventory(8));
        assertTrue(InventorySwap.fromInventory(9));
        assertTrue(InventorySwap.fromInventory(35));
        assertFalse(InventorySwap.fromInventory(36));
        assertFalse(InventorySwap.fromInventory(BlockPlacer.OFFHAND));
        assertFalse(InventorySwap.fromInventory(BlockPlacer.NONE));
    }

    @Test
    void modeIsAltForTheMainInventory() {
        assertEquals(SwapMode.Alt, InventorySwap.mode(20, SwapMode.Silent));
        assertEquals(SwapMode.Silent, InventorySwap.mode(4, SwapMode.Silent));
        assertEquals(SwapMode.Normal, InventorySwap.mode(BlockPlacer.OFFHAND, SwapMode.Normal));
    }

    @Test
    void whereNamesTheSearchedSlots() {
        assertEquals("in the hotbar or inventory", InventorySwap.where(true));
        assertEquals("in the hotbar", InventorySwap.where(false));
    }
}
