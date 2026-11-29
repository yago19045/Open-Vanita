package vanita.client.impl.util.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static vanita.client.impl.util.world.MineAction.Output.BREAK;
import static vanita.client.impl.util.world.MineAction.Output.CANCEL;
import static vanita.client.impl.util.world.MineAction.Output.DONE;
import static vanita.client.impl.util.world.MineAction.Output.NONE;
import static vanita.client.impl.util.world.MineAction.Output.REBREAK;
import static vanita.client.impl.util.world.MineAction.Output.RESTART;
import static vanita.client.impl.util.world.MineAction.Stage.INSTANT;
import static vanita.client.impl.util.world.MineAction.Stage.MINING;
import static vanita.client.impl.util.world.MineAction.Stage.READY;
import static vanita.client.impl.util.world.MineAction.Stage.SENT;

class MineActionTest {
    @Test
    void unlimitedWatchKeepsProgressWithoutSendingBreaksUntilReplacement() {
        MineAction action = new MineAction("ender_chest");
        assertEquals(BREAK, action.tick("ender_chest", false, 1f, 1f, true, 0, 0, 0));
        action.sent(0);
        assertEquals(NONE, action.tick(null, true, 0, 1f, true, 0, 0, 50));
        for (int tick = 2; tick < 10000; tick++) {
            assertEquals(NONE, action.tick(null, true, 0, 1f, true, 0, 0, tick * 50L));
        }
        assertEquals(1f, action.progress());
        assertEquals(INSTANT, action.stage());
        assertEquals(REBREAK, action.tick("obsidian", false, 0, 1f, true, 0, 0, 500000));
        assertEquals("obsidian", action.block());
        assertEquals(1f, action.progress());
    }

    private static final String OBSIDIAN = "obsidian";
    private static final String ENDER_CHEST = "ender_chest";

    @Test
    void restartClearsTheProgressOfABlockStillBeingMined() {
        MineAction action = new MineAction(OBSIDIAN);
        tick(action, false, 0);
        tick(action, false, 50);
        assertEquals(true, action.restart());
        assertEquals(MINING, action.stage());
        assertEquals(0f, action.progress(), 1e-6f);
        assertEquals(0f, action.prevProgress(), 1e-6f);
    }

    @Test
    void restartAlsoTakesABlockReadyToBreak() {
        MineAction action = new MineAction(OBSIDIAN);
        tick(action, false, 0);
        tick(action, false, 50);
        tick(action, false, 100);
        tick(action, false, 150);
        assertEquals(READY, action.stage());
        assertEquals(true, action.restart());
        assertEquals(MINING, action.stage());
    }

    @Test
    void restartLeavesASentBreakAlone() {
        MineAction action = new MineAction(OBSIDIAN);
        tick(action, false, 0);
        tick(action, false, 50);
        tick(action, false, 100);
        tick(action, false, 150);
        action.sent(150);
        assertEquals(false, action.restart());
        assertEquals(SENT, action.stage());
    }

    @Test
    void minesThenBreaksThenEndsOnceTheBlockIsGone() {
        MineAction action = new MineAction(OBSIDIAN);
        assertEquals(NONE, tick(action, false, 0));
        assertEquals(NONE, tick(action, false, 50));
        assertEquals(NONE, tick(action, false, 100));
        assertEquals(MINING, action.stage());
        assertEquals(BREAK, tick(action, false, 150));
        assertEquals(READY, action.stage());
        assertEquals(1f, action.progress(), 1e-6f);

        action.sent(150);
        assertEquals(SENT, action.stage());
        assertEquals(1, action.attempts());
        // Gone, but still inside the restart window.
        assertEquals(NONE, tick(action, true, 200));
        assertEquals(DONE, tick(action, true, 350));
    }

    @Test
    void readyAsksForTheBreakUntilItIsSent() {
        MineAction action = ready();
        assertEquals(BREAK, tick(action, false, 50));
        assertEquals(BREAK, tick(action, false, 100));
        assertEquals(1f, action.progress(), 1e-6f);
        assertEquals(1f, action.prevProgress(), 1e-6f);
    }

    @Test
    void aHigherThresholdSendsReadyBackToMining() {
        MineAction action = new MineAction(OBSIDIAN);
        for (int i = 0; i < 2; i++) action.tick(OBSIDIAN, false, 0.25f, 0.7f, false, 0, 60, 0);
        assertEquals(BREAK, action.tick(OBSIDIAN, false, 0.25f, 0.7f, false, 0, 60, 0));
        // Moved to the secondary: it now waits for the whole break.
        assertEquals(NONE, action.tick(OBSIDIAN, false, 0.1f, 1f, false, 0, 60, 50));
        assertEquals(MINING, action.stage());
        assertEquals(0.85f, action.progress(), 1e-6f);
    }

    @Test
    void aBreakWithNoResultRestartsAfter200Ms() {
        MineAction action = ready();
        action.sent(1000);
        assertEquals(NONE, tick(action, false, 1100));
        assertEquals(RESTART, tick(action, false, 1200));
        assertEquals(1, action.failedAttempts());
        assertEquals(MINING, action.stage());
        assertEquals(0f, action.progress());
        assertEquals(0f, action.prevProgress());
    }

    @Test
    void aConfirmedBreakClearsPreviousFailures() {
        MineAction action = ready();
        action.sent(1000);
        assertEquals(RESTART, tick(action, false, 1200));
        assertEquals(1, action.failedAttempts());
        for (int i = 0; i < 4; i++) {
            action.tick(OBSIDIAN, false, 0.25f, 1.1f, false, 0, 60, 1250 + i * 50L);
        }
        assertEquals(BREAK, action.tick(OBSIDIAN, false, 0.25f, 1.1f, false, 0, 60, 1500));
        action.sent(1500);
        assertEquals(NONE, tick(action, true, 1550));
        assertEquals(1, action.failedAttempts());
        assertEquals(DONE, tick(action, true, 1700));
        assertEquals(0, action.failedAttempts());
    }

    @Test
    void aClientRemovedBlockTheServerPutsBackIsMinedAgain() {
        MineAction action = ready();
        action.sent(1000);
        assertEquals(NONE, tick(action, true, 1050));
        assertEquals(RESTART, tick(action, false, 1200));
        assertEquals(1, action.failedAttempts());
    }

    @Test
    void aLongerWindowWaitsForASlowServer() {
        MineAction action = ready();
        action.sent(1000, 450);
        assertEquals(NONE, tick(action, false, 1200));
        assertEquals(NONE, tick(action, false, 1449));
        assertEquals(RESTART, tick(action, false, 1450));
    }

    @Test
    void theWindowNeverDropsBelowTheFloor() {
        MineAction action = ready();
        action.sent(1000, 50);
        assertEquals(NONE, tick(action, true, 1100));
        assertEquals(DONE, tick(action, true, 1200));
    }

    @Test
    void instantBreaksAReturnedBlockAfterTheDelay() {
        MineAction action = ready();
        action.sent(1000);
        assertEquals(NONE, instantTick(action, true, 2, 60));
        assertEquals(INSTANT, action.stage());
        assertEquals(NONE, instantTick(action, false, 2, 60));
        assertEquals(REBREAK, instantTick(action, false, 2, 60));
        assertEquals(INSTANT, action.stage());
        // The count starts again after each break.
        assertEquals(NONE, instantTick(action, false, 2, 60));
        assertEquals(REBREAK, instantTick(action, false, 2, 60));
    }

    @Test
    void instantDelayZeroBreaksOnTheFirstTickBack() {
        MineAction action = ready();
        action.sent(1000);
        instantTick(action, true, 0, 60);
        assertEquals(REBREAK, instantTick(action, false, 0, 60));
    }

    @Test
    void instantEndsAfterTheTimeoutWithoutTheBlock() {
        MineAction action = ready();
        action.sent(1000);
        instantTick(action, true, 0, 3);
        assertEquals(NONE, instantTick(action, true, 0, 3));
        assertEquals(NONE, instantTick(action, true, 0, 3));
        assertEquals(CANCEL, instantTick(action, true, 0, 3));
    }

    @Test
    void theBlockComingBackResetsTheTimeout() {
        MineAction action = ready();
        action.sent(1000);
        instantTick(action, true, 5, 2);
        assertEquals(NONE, instantTick(action, true, 5, 2));
        assertEquals(NONE, instantTick(action, false, 5, 2));
        assertEquals(NONE, instantTick(action, true, 5, 2));
        assertEquals(CANCEL, instantTick(action, true, 5, 2));
    }

    @Test
    void aReplacedBlockKeepsItsProgress() {
        MineAction action = new MineAction(OBSIDIAN);
        tick(action, false, 0);
        action.tick(ENDER_CHEST, false, 0.25f, 1f, false, 0, 60, 50);
        assertEquals(ENDER_CHEST, action.block());
        assertEquals(0.5f, action.progress(), 1e-6f);
        assertEquals(MINING, action.stage());
    }

    @Test
    void aBlockGoneWhileMiningEndsTheAction() {
        MineAction action = new MineAction(OBSIDIAN);
        assertEquals(DONE, tick(action, true, 0));
    }

    private static MineAction.Output tick(MineAction action, boolean gone, long now) {
        return action.tick(OBSIDIAN, gone, 0.25f, 1f, false, 0, 60, now);
    }

    private static MineAction.Output instantTick(MineAction action, boolean gone, int delay, int timeout) {
        return action.tick(OBSIDIAN, gone, 0.25f, 1f, true, delay, timeout, 1050);
    }

    /** Four ticks of 0.25 reach the threshold of 1. */
    private static MineAction ready() {
        MineAction action = new MineAction(OBSIDIAN);
        for (int i = 0; i < 4; i++) tick(action, false, 0);
        assertEquals(READY, action.stage());
        return action;
    }
}
