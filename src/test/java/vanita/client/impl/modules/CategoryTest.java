package vanita.client.impl.modules;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CategoryTest {
    @Test
    void farmModulesMoveToFarmOnlyWhileTheOptionIsOn() {
        assertEquals(Module.Category.FARM, Module.Category.shown(Module.Category.PLAYER, true, true));
        assertEquals(Module.Category.PLAYER, Module.Category.shown(Module.Category.PLAYER, true, false));
        assertEquals(Module.Category.COMBAT, Module.Category.shown(Module.Category.COMBAT, false, true));
    }
}
