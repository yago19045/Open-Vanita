package vanita.client.impl.modules.categories.misc;

import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import org.junit.jupiter.api.Test;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MultiTaskTest {

    @Test
    void defaultsLetEverythingRun() {
        MultiTask module = new MultiTask();
        assertSame(module, MultiTask.INSTANCE);
        assertEquals(MultiTask.Mode.Always, module.mode.get());
        for (String name : MultiTask.MODULES) {
            assertTrue(module.allows(name), name);
            assertEquals("Modules/" + name, module.allowedSetting(name).getPath());
        }
        assertTrue(module.allows("NotInTheList"));
    }

    @Test
    void modulesAreInAlphabeticalOrder() {
        String[] sorted = MultiTask.MODULES.clone();
        java.util.Arrays.sort(sorted);
        assertEquals(java.util.List.of(sorted), java.util.List.of(MultiTask.MODULES));
    }

    @Test
    void restrictionFollowsMode() {
        InteractionHand main = InteractionHand.MAIN_HAND, off = InteractionHand.OFF_HAND;
        assertFalse(MultiTask.restricted(MultiTask.Mode.Always, true, false, main));
        assertTrue(MultiTask.restricted(MultiTask.Mode.Strict, true, false, main));
        assertTrue(MultiTask.restricted(MultiTask.Mode.None, true, false, off));
        assertTrue(MultiTask.restricted(MultiTask.Mode.Offhand, true, false, main));
        assertFalse(MultiTask.restricted(MultiTask.Mode.Offhand, true, false, off));
        assertFalse(MultiTask.restricted(MultiTask.Mode.Strict, false, false, main));
        assertFalse(MultiTask.restricted(MultiTask.Mode.Strict, true, true, main));
    }

    @Test
    void anOldConfigsEatingTogglesMoveHere() {
        MultiTask module = new MultiTask();
        module.migrate(JsonParser.parseString("""
                {"MultiTask": {"enabled": true},
                 "HoleFill": {"settings": {"MultiTask": false}},
                 "WebAura": {"settings": {"MultiTask": true}},
                 "Speedmine": {"settings": {"WhileEating": false}}}""").getAsJsonObject());
        assertEquals(MultiTask.Mode.Strict, module.mode.get());
        assertFalse(module.allows("HoleFill"));
        assertTrue(module.allows("WebAura"));
        assertFalse(module.allows("Speedmine"));
        assertTrue(module.allows("PearlCatch"));
    }

    @Test
    void anOldConfigWithEverythingOnStaysAlways() {
        MultiTask module = new MultiTask();
        module.migrate(JsonParser.parseString("{\"HoleFill\": {\"settings\": {\"MultiTask\": true}}}").getAsJsonObject());
        assertEquals(MultiTask.Mode.Always, module.mode.get());
    }

    @Test
    void aConfigWithTheNewMultiTaskKeepsItsOwnSettings() {
        MultiTask module = new MultiTask();
        module.migrate(JsonParser.parseString("""
                {"MultiTask": {"settings": {"Mode": "Always"}},
                 "HoleFill": {"settings": {"MultiTask": false}}}""").getAsJsonObject());
        assertEquals(MultiTask.Mode.Always, module.mode.get());
        assertTrue(module.allows("HoleFill"));
    }

    @Test
    void onlyAConfirmedPlacementRestartsTheEatInStrict() {
        MultiTask module = new MultiTask();
        module.enable();
        module.mode.set(MultiTask.Mode.Strict);
        BlockPos pos = new BlockPos(1, 2, 3);
        module.acknowledged(pos);
        assertFalse(module.restartPending());
        MultiTask.notePlaced(pos);
        module.acknowledged(new BlockPos(9, 9, 9));
        assertFalse(module.restartPending());
        module.acknowledged(pos);
        assertTrue(module.restartPending());
    }

    @Test
    void alwaysDoesNotRestartTheEat() {
        MultiTask module = new MultiTask();
        module.enable();
        BlockPos pos = new BlockPos(1, 2, 3);
        MultiTask.notePlaced(pos);
        module.acknowledged(pos);
        assertFalse(module.restartPending());
    }

    @Test
    void onlyAlwaysLetsASwapCutTheEat() {
        assertFalse(MultiTask.eatBlocksSwap(false, false, null));
        assertEquals(SwapMode.Alt, MultiTask.eatSafe(SwapMode.Silent, true, false));
        assertEquals(SwapMode.Silent, MultiTask.eatSafe(SwapMode.Silent, true, true));
        assertEquals(SwapMode.Silent, MultiTask.eatSafe(SwapMode.Silent, false, false));
        assertEquals(SwapMode.Normal, MultiTask.eatSafe(SwapMode.Normal, true, false));
        assertFalse(MultiTask.eatBlocksSwap(true, true, MultiTask.Mode.Always));
        assertTrue(MultiTask.eatBlocksSwap(true, false, MultiTask.Mode.Always));
        assertTrue(MultiTask.eatBlocksSwap(true, true, MultiTask.Mode.Strict));
        assertTrue(MultiTask.eatBlocksSwap(true, true, MultiTask.Mode.Offhand));
    }
}
