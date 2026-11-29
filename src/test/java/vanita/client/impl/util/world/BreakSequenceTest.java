package vanita.client.impl.util.world;

import org.junit.jupiter.api.Test;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static vanita.client.impl.util.world.BreakSequence.Step.ABORT;
import static vanita.client.impl.util.world.BreakSequence.Step.ABORT_FAR;
import static vanita.client.impl.util.world.BreakSequence.Step.RESTOP;
import static vanita.client.impl.util.world.BreakSequence.Step.ROTATE;
import static vanita.client.impl.util.world.BreakSequence.Step.START;
import static vanita.client.impl.util.world.BreakSequence.Step.STOP;
import static vanita.client.impl.util.world.BreakSequence.Step.SWING;

class BreakSequenceTest {

    @Test
    void plainBreakStopsThenSwings() {
        assertEquals(List.of(STOP, SWING), BreakSequence.of(false, false, false, false));
    }

    @Test
    void packetRotationComesFirst() {
        assertEquals(List.of(ROTATE, STOP, SWING), BreakSequence.of(true, false, false, false));
    }

    @Test
    void grimAddsTheFarAbortAfterTheStop() {
        assertEquals(List.of(STOP, ABORT_FAR, SWING), BreakSequence.of(false, true, false, false));
    }

    @Test
    void grimV3SwingsWithTheToolBeforeTheStop() {
        assertEquals(List.of(ROTATE, SWING, STOP, ABORT_FAR, SWING), BreakSequence.of(true, true, true, false));
    }

    @Test
    void silentBreaksThroughTheInventorySoNoSlotPacketRestartsTheMining() {
        assertEquals(SwapMode.Alt, BreakSequence.swap(SwapMode.Silent));
        assertEquals(SwapMode.Alt, BreakSequence.swap(SwapMode.Alt));
        assertEquals(SwapMode.Normal, BreakSequence.swap(SwapMode.Normal));
        assertEquals(SwapMode.None, BreakSequence.swap(SwapMode.None));
    }

    @Test
    void eatingWithAHotbarToolSwapsThroughTheHotbar() {
        // The server left every inventory swap undone while eating (fightlog 2026-11-07: 19 of 19 STOPs with the food).
        assertEquals(SwapMode.Silent, BreakSequence.swap(SwapMode.Silent, true));
        assertEquals(SwapMode.Silent, BreakSequence.swap(SwapMode.Alt, true));
        assertEquals(SwapMode.Alt, BreakSequence.swap(SwapMode.Silent, false));
        assertEquals(SwapMode.Normal, BreakSequence.swap(SwapMode.Normal, true));
        assertEquals(SwapMode.None, BreakSequence.swap(SwapMode.None, true));
    }

    @Test
    void eatingPutsTheToolInATickBeforeTheBreak() {
        // fightlog 23-21-55: SLOT, STOP, SLOT back in one tick got no answer, Efficiency only counts from a server tick.
        assertTrue(BreakSequence.swapFirst(SwapMode.Silent, true, false));
        assertFalse(BreakSequence.swapFirst(SwapMode.Silent, true, true));
        assertFalse(BreakSequence.swapFirst(SwapMode.Silent, false, false));
        assertFalse(BreakSequence.swapFirst(SwapMode.Alt, false, false));
    }

    @Test
    void instantEatSwapGoesThroughTheInventory() {
        assertEquals(SwapMode.Alt, BreakSequence.swap(SwapMode.Silent, true, true));
        assertEquals(SwapMode.Alt, BreakSequence.swap(SwapMode.Alt, true, true));
        assertEquals(SwapMode.None, BreakSequence.swap(SwapMode.None, true, true));
        assertEquals(SwapMode.Silent, BreakSequence.swap(SwapMode.Silent, true, false));
        assertEquals(BreakSequence.swap(SwapMode.Silent), BreakSequence.swap(SwapMode.Silent, false, true));
    }

    @Test
    void wavePacketsFollowTheStopInOrder() {
        assertEquals(List.of(SWING, STOP, ABORT, RESTOP, START, ABORT, SWING), BreakSequence.of(false, false, false, true));
    }

    @Test
    void waveKeepsRotationFirstAndTheFarAbortAfterIt() {
        assertEquals(List.of(ROTATE, SWING, STOP, ABORT, RESTOP, START, ABORT, ABORT_FAR, SWING), BreakSequence.of(true, true, true, true));
    }
}
