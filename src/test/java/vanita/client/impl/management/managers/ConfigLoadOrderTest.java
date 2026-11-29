package vanita.client.impl.management.managers;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.AntiCheat;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConfigLoadOrderTest {

    static final class Plain extends Module {
        Plain(String name, Category category) { super(name, "", category); }
    }

    @AfterEach
    void forgetTheInstance() {
        AntiCheat.INSTANCE = null;
    }

    @Test
    void antiCheatLoadsFirstAndTheRestKeepTheirOrder() {
        Module client = new Plain("ClickGui", Module.Category.CLIENT);
        Module surround = new Plain("Surround", Module.Category.COMBAT);
        Module antiCheat = new AntiCheat();
        Module holeFill = new Plain("HoleFill", Module.Category.COMBAT);
        assertEquals(List.of(antiCheat, client, surround, holeFill),
                ConfigManager.loadOrder(List.of(client, surround, antiCheat, holeFill)));
    }

    @Test
    void withoutAntiCheatTheOrderStays() {
        Module a = new Plain("A", Module.Category.COMBAT);
        Module b = new Plain("B", Module.Category.MISC);
        assertEquals(List.of(a, b), ConfigManager.loadOrder(List.of(a, b)));
    }
}
