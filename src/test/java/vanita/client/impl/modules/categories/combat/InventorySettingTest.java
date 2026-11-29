package vanita.client.impl.modules.categories.combat;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.player.Scaffold;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventorySettingTest {

    @BeforeAll
    static void bootstrap() {
        // AntiPhase's materials read Items.
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void surroundTakesBlocksFromTheInventoryByDefaultRightAfterSwap() {
        Surround module = new Surround();
        assertTrue(module.inventory.get());
        assertFollows(module, "Swap");
    }

    @Test
    void swapNoneNeverSearchesTheInventory() {
        Surround module = new Surround();
        assertTrue(module.useInventory());
        module.swap.set(SwapMode.None);
        assertFalse(module.useInventory());
        module.swap.set(SwapMode.Alt);
        module.inventory.set(false);
        assertFalse(module.useInventory());
    }

    @Test
    void scaffoldTakesBlocksFromTheInventoryByDefaultRightAfterSwap() {
        Scaffold module = new Scaffold();
        assertTrue(module.inventory.get());
        assertFollows(module, "Swap");
    }

    @Test
    void antiPhaseTakesTheMaterialFromTheInventoryByDefault() {
        AntiPhase module = new AntiPhase();
        assertTrue(module.inventory.get());
        assertFollows(module, "Material");
    }

    @Test
    void autoCrystalTakesCrystalsFromTheInventoryByDefaultRightAfterSwap() {
        AutoCrystal module = new AutoCrystal();
        assertTrue(module.inventory.get());
        assertFollows(module, "Swap");
    }

    @Test
    void autoCrystalFallsBackToTheInventoryOnlyForHotbarModes() {
        AutoCrystal module = new AutoCrystal();
        assertTrue(module.fallsBackToInventory(SwapMode.Silent));
        assertTrue(module.fallsBackToInventory(SwapMode.Normal));
        assertTrue(module.fallsBackToInventory(SwapMode.SilentVisual));
        // Alt already searches the whole inventory; None only uses what is held.
        assertFalse(module.fallsBackToInventory(SwapMode.Alt));
        assertFalse(module.fallsBackToInventory(SwapMode.None));
        module.inventory.set(false);
        assertFalse(module.fallsBackToInventory(SwapMode.Silent));
    }

    @Test
    void autoCrystalBasePlaceTakesObsidianFromTheInventoryOnlyWithInventory() {
        AutoCrystal module = new AutoCrystal();
        assertEquals(36, module.baseSearchEnd(SwapMode.Silent));
        assertEquals(36, module.baseSearchEnd(SwapMode.Alt));
        assertEquals(9, module.baseSearchEnd(SwapMode.None));
        module.inventory.set(false);
        // Before the option, the base obsidian came from the hotbar only, Alt included.
        assertEquals(9, module.baseSearchEnd(SwapMode.Alt));
        assertEquals(9, module.baseSearchEnd(SwapMode.Silent));
    }

    @Test
    void grimCrystalTakesTheHotbarFirstAndTheInventoryOnlyWhenAllowed() {
        // Crystals at hotbar 6 and inventory 12: the hotbar wins either way.
        assertEquals(6, GrimCrystal.findSlot(slot -> slot == 6 || slot == 12, true));
        assertEquals(6, GrimCrystal.findSlot(slot -> slot == 6 || slot == 12, false));
        // Only in the inventory: found with Inventory, not without.
        assertEquals(12, GrimCrystal.findSlot(slot -> slot == 12, true));
        assertEquals(-1, GrimCrystal.findSlot(slot -> slot == 12, false));
        assertEquals(-1, GrimCrystal.findSlot(slot -> slot == 36, true));
    }

    @Test
    void autoExpTakesBottlesFromTheInventoryByDefaultRightAfterSwap() {
        AutoExp module = new AutoExp();
        assertTrue(module.inventory.get());
        assertFollows(module, "Swap");
    }

    @Test
    void autoExpFallsBackToTheInventoryOnlyForHotbarModes() {
        AutoExp module = new AutoExp();
        assertTrue(module.fallsBackToInventory(SwapMode.Silent));
        assertFalse(module.fallsBackToInventory(SwapMode.Alt));
        assertFalse(module.fallsBackToInventory(SwapMode.None));
        module.inventory.set(false);
        assertFalse(module.fallsBackToInventory(SwapMode.Normal));
    }

    private static void assertFollows(Module module, String previous) {
        List<String> names = module.getSettings().stream().map(Setting::getName).toList();
        int index = names.indexOf("Inventory");
        assertTrue(index > 0, names.toString());
        assertEquals(previous, names.get(index - 1), names.toString());
    }

    @Test
    void selfDefenseHitsOnlyAnEnemyCrystalThatLeavesYouAlive() {
        // An enemy crystal that deals 12 of your 20: hit it, whatever GrimMaxSelf says.
        assertTrue(GrimCrystal.defends(true, false, true, 12f, 20f));
        // Lethal or inside the 1.5 margin: never.
        assertFalse(GrimCrystal.defends(true, false, true, 19f, 20f));
        // Ours, out of every enemy's reach, or the setting off: the normal rules decide.
        assertFalse(GrimCrystal.defends(true, true, true, 2f, 20f));
        assertFalse(GrimCrystal.defends(true, false, false, 2f, 20f));
        assertFalse(GrimCrystal.defends(false, false, true, 2f, 20f));
    }
}
