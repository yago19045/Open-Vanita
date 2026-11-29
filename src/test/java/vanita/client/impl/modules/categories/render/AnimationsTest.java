package vanita.client.impl.modules.categories.render;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

class AnimationsTest {

    @Test
    void exposesRenderMetadata() {
        Animations module = new Animations();

        assertEquals("Animations", module.getName());
        assertEquals(Module.Category.RENDER, module.getCategory());
        assertSame(module, Animations.INSTANCE);
    }

    @Test
    void defaultsAreVanilla() {
        Animations module = new Animations();

        assertEquals(1f, module.playerScale.getFloat());
        assertFalse(module.playerStatic.get());
        assertEquals(1f, module.crystalSpeed.getFloat());
        assertEquals(1f, module.crystalScale.getFloat());
        assertEquals(1f, module.crystalBounce.getFloat());
    }

    @Test
    void disabledModuleIsVanillaWhateverTheSettings() {
        Animations module = new Animations();
        module.playerScale.set(2.5f);
        module.playerStatic.set(true);
        module.crystalSpeed.set(0f);
        module.crystalScale.set(0.5f);
        module.crystalBounce.set(3f);

        assertEquals(1f, Animations.playerScale());
        assertFalse(Animations.playerStatic());
        assertEquals(1f, Animations.crystalSpeed());
        assertEquals(1f, Animations.crystalScale());
        assertEquals(1f, Animations.crystalBounce());
    }

    @Test
    void factorFollowsModuleAndGroup() {
        Animations module = new Animations();
        module.crystalSpeed.set(4f);

        assertEquals(4f, Animations.factor(true, module.crystal, module.crystalSpeed));
        assertEquals(1f, Animations.factor(false, module.crystal, module.crystalSpeed));

        module.crystal.set(false);
        assertEquals(1f, Animations.factor(true, module.crystal, module.crystalSpeed));
    }

    @Test
    void zeroIsAllowedWhereItMeansStill() {
        Animations module = new Animations();
        module.crystalSpeed.set(0f);
        module.crystalBounce.set(0f);

        assertEquals(0f, Animations.factor(true, module.crystal, module.crystalSpeed));
        assertEquals(0f, Animations.factor(true, module.crystal, module.crystalBounce));
    }

    @Test
    void crystalBounceOnlyScalesTheSwingAboveTheLowestPoint() {
        float lowest = -22.4f;
        float highest = -9.6f;

        // 1 is vanilla.
        assertEquals(lowest, Animations.crystalLift(lowest, 1f), 1e-4f);
        assertEquals(highest, Animations.crystalLift(highest, 1f), 1e-4f);
        // 0 rests at the lowest point instead of jumping to lift 0.
        assertEquals(lowest, Animations.crystalLift(highest, 0f), 1e-4f);
        // Above 1 the bottom stays put and only the top rises.
        assertEquals(lowest, Animations.crystalLift(lowest, 3f), 1e-4f);
        assertEquals(lowest + 3f * (highest - lowest), Animations.crystalLift(highest, 3f), 1e-4f);
    }
}
