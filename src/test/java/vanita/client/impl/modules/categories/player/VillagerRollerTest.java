package vanita.client.impl.modules.categories.player;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VillagerRollerTest {
    @Test
    void theListReadsNamesAndOptionalLevels() {
        List<VillagerRoller.Want> wants = VillagerRoller.wants(" Mending, protection 4,fire protection , ,minecraft:unbreaking 3");
        assertEquals(List.of(
                new VillagerRoller.Want("minecraft:mending", 0),
                new VillagerRoller.Want("minecraft:protection", 4),
                new VillagerRoller.Want("minecraft:fire_protection", 0),
                new VillagerRoller.Want("minecraft:unbreaking", 3)), wants);
    }

    @Test
    void noLevelWantsTheMaxAndPriceCaps() {
        List<VillagerRoller.Want> wants = VillagerRoller.wants("protection, sharpness 3");
        assertTrue(VillagerRoller.matches(wants, "minecraft:protection", 4, 4, 20, 0));
        assertFalse(VillagerRoller.matches(wants, "minecraft:protection", 3, 4, 20, 0));
        assertTrue(VillagerRoller.matches(wants, "minecraft:sharpness", 4, 5, 20, 0));
        assertFalse(VillagerRoller.matches(wants, "minecraft:sharpness", 2, 5, 20, 0));
        assertFalse(VillagerRoller.matches(wants, "minecraft:protection", 4, 4, 30, 25));
        assertFalse(VillagerRoller.matches(wants, "minecraft:mending", 1, 1, 10, 0));
    }
}
