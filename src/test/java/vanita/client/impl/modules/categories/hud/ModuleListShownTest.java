package vanita.client.impl.modules.categories.hud;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Module;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleListShownTest {

    static final class Plain extends Module {
        Plain(String name) { super(name, "", Category.COMBAT); }
    }

    @Test
    void aListedModuleSlidesIn() {
        Module a = new Plain("A");
        Map<Module, Float> shown = new HashMap<>();
        ModuleList.advance(shown, List.of(a), m -> true, true, 0.25f);
        assertEquals(0.25f, shown.get(a), 1e-6f);
        ModuleList.advance(shown, List.of(a), m -> true, true, 1f);
        assertEquals(1f, shown.get(a), 1e-6f);
    }

    @Test
    void aModuleNoLongerListedSlidesOutAndLeaves() {
        Module a = new Plain("A");
        Map<Module, Float> shown = new HashMap<>(Map.of(a, 0.5f));
        ModuleList.advance(shown, List.of(a), m -> false, true, 0.25f);
        assertEquals(0.25f, shown.get(a), 1e-6f);
        ModuleList.advance(shown, List.of(a), m -> false, true, 0.25f);
        assertFalse(shown.containsKey(a));
    }

    @Test
    void withoutAnimationItIsAllOrNothing() {
        Module a = new Plain("A");
        Module b = new Plain("B");
        Map<Module, Float> shown = new HashMap<>(Map.of(b, 0.4f));
        Set<Module> on = Set.of(a);
        ModuleList.advance(shown, List.of(a, b), on::contains, false, 0.01f);
        assertEquals(1f, shown.get(a), 1e-6f);
        assertFalse(shown.containsKey(b));
    }

    @Test
    void onlyTheModulesPassedAreVisited() {
        // render() passes all() so a module of the other AntiCheat set still slides out after a Mode change.
        Module old = new Plain("Old");
        Map<Module, Float> shown = new HashMap<>(Map.of(old, 1f));
        ModuleList.advance(shown, List.of(), m -> false, true, 1f);
        assertTrue(shown.containsKey(old));
        ModuleList.advance(shown, List.of(old), m -> false, true, 1f);
        assertFalse(shown.containsKey(old));
    }
}
