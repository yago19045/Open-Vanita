package vanita.client.impl.modules.categories.player;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.Setting;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryOptionTest {

    @Test
    void phaseTakesThePearlFromTheInventoryByDefault() {
        Phase module = new Phase();
        assertTrue(module.inventory.get());
        assertFollows(module, "CobWeb");
    }

    @Test
    void phaseSaysWhereItLookedForThePearl() {
        assertEquals("no ender pearl in the hotbar, offhand or inventory", Phase.noPearl(true));
        assertEquals("no ender pearl in the hotbar or offhand", Phase.noPearl(false));
    }

    private static void assertFollows(Module module, String previous) {
        List<String> names = module.getSettings().stream().map(Setting::getName).toList();
        int index = names.indexOf("Inventory");
        assertTrue(index > 0, names.toString());
        assertEquals(previous, names.get(index - 1), names.toString());
    }
}
