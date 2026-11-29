package vanita.client.impl.grim.mine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GrimMineCoreTest {
    private static final BlockPos A = new BlockPos(1, 64, 0);
    private static final BlockPos B = new BlockPos(2, 64, 0);

    /** Logs every packet and swap; the world is a set of air blocks, the tool is slot 3 unless told otherwise. */
    private static final class FakePort implements GrimMinePort {
        final List<String> log = new ArrayList<>();
        final Set<BlockPos> air = new HashSet<>();
        final Set<BlockPos> unbreakable = new HashSet<>();
        final Set<BlockPos> unselected = new HashSet<>();
        final Set<BlockPos> held = new HashSet<>();
        int tool = 3;
        int inHand = 3;
        boolean using;
        boolean canSwap = true;
        long now = 10_000;
        float perTick = 0.125f;
        /** Sequences sent; the server answers each at once unless answering is off, then only up to acked. */
        int sequence = -1;
        boolean answering = true;
        int acked = -1;
        GrimMineCore core;

        @Override public boolean air(BlockPos pos) { return air.contains(pos); }
        @Override public boolean unbreakable(BlockPos pos) { return unbreakable.contains(pos); }
        @Override public boolean selected(BlockPos pos) { return !unselected.contains(pos); }
        @Override public boolean held(BlockPos pos) { return held.contains(pos); }
        @Override public Direction face(BlockPos pos) { return Direction.UP; }
        @Override public int bestTool(BlockPos pos) { return tool; }
        @Override public boolean toolInHand(int slot) { return slot == inHand; }
        @Override public float perTick(BlockPos pos, int slot, boolean grounded) { return grounded ? perTick : perTick / 5f; }
        boolean ground = true;
        @Override public boolean onGround() { return ground; }
        @Override public boolean fallFlying() { return false; }
        @Override public boolean usingItem() { return using; }
        @Override public void start(BlockPos pos, Direction face) { sequence++; log.add("START " + pos.getX()); }
        @Override public void fakeStart() { sequence++; log.add("FAKE"); }
        @Override public void stop(BlockPos pos, Direction face) { sequence++; log.add("STOP " + pos.getX()); core.stopSent(); }
        @Override public boolean stopWith(int slot, BlockPos pos, Direction face) {
            if (!canSwap) return false;
            log.add("SWAP " + slot);
            stop(pos, face);
            log.add("BACK");
            return true;
        }
        @Override public boolean hold(int slot) {
            if (!canSwap) return false;
            log.add("HOLD " + slot);
            return true;
        }
        @Override public void release() { log.add("RELEASE"); }
        @Override public long now() { return now; }
        @Override public int sequence() { return sequence; }
        @Override public boolean answered(int sequence) { return answering || sequence <= acked; }
    }

    private static GrimMineConfig config(boolean instant, boolean doubleBreak) {
        // Speed 0.5 with 0.125 per tick: 0.25 a tick, the primary is done after 4 steps.
        return new GrimMineConfig(0.5f, instant, doubleBreak, true, true, true, true, 10, 10);
    }

    private static FakePort port(GrimMineConfig config) {
        FakePort port = new FakePort();
        port.core = new GrimMineCore(port, () -> config);
        return port;
    }

    @Test
    void aHeldBlockGetsNoStopUntilItIsLetGo() {
        FakePort port = port(config(true, false));
        port.core.request(A, 10, true);
        port.held.add(A);
        for (int i = 0; i < 8; i++) port.core.tick();
        assertFalse(port.log.contains("STOP 1"), "held at full progress");
        port.held.clear();
        port.core.tick();
        assertTrue(port.log.contains("STOP 1"));
    }

    @Test
    void aHeldInstantBlockIsNotBrokenOnTheStart() {
        FakePort port = port(config(true, false));
        port.perTick = 2f;
        port.held.add(A);
        port.core.request(A, 10, true);
        port.core.tick();
        assertFalse(port.log.contains("STOP 1"));
        assertEquals(1, port.log.stream().filter(e -> e.equals("START 1")).count());
    }

    @Test
    void aClickSendsStartFakeAndTheEarlyStopThatMakesTheSecond() {
        FakePort port = port(config(true, true));
        assertTrue(port.core.request(A, 10, true));
        assertEquals(List.of("START 1", "FAKE", "STOP 1"), port.log);
        assertEquals(A, port.core.primaryPos());
        assertEquals(A, port.core.secondPos());
        assertEquals(0f, port.core.primaryProgress());
    }

    @Test
    void withoutDoubleBreakThereIsNoEarlyStopAndNoSecond() {
        FakePort port = port(config(true, false));
        port.core.request(A, 10, true);
        assertEquals(List.of("START 1", "FAKE"), port.log);
        assertNull(port.core.secondPos());
    }

    @Test
    void theSecondBlockWaitsForTheCooldownAndTheFirstStaysAsSecond() {
        FakePort port = port(config(true, true));
        port.core.request(A, 10, true);
        port.log.clear();
        port.now += 100;
        assertTrue(port.core.request(B, 10, true));
        assertEquals(List.of(), port.log, "no START within 280 ms of the last STOP");
        port.now += GrimMineCore.COOLDOWN_MS;
        port.core.tick();
        assertEquals(List.of("START 2", "FAKE", "STOP 2"), port.log.subList(0, 3));
        assertEquals(B, port.core.primaryPos());
        assertEquals(A, port.core.secondPos(), "A is still the server's delayed destroy");
    }

    @Test
    void thePrimarySendsItsStopAfterFourSteps() {
        FakePort port = port(config(true, false));
        port.core.request(A, 10, true);
        port.log.clear();
        for (int i = 0; i < 3; i++) port.core.tick();
        assertEquals(List.of(), port.log);
        port.core.tick();
        assertEquals(List.of("STOP 1"), port.log);
    }

    @Test
    void aToolNotInHandIsSwappedInForTheStop() {
        FakePort port = port(config(true, false));
        port.inHand = 0;
        port.core.request(A, 10, true);
        port.log.clear();
        for (int i = 0; i < 4; i++) port.core.tick();
        assertEquals(List.of("SWAP 3", "STOP 1", "BACK"), port.log);
    }

    @Test
    void theSecondHoldsTheToolAtFullProgressAndReleasesWhenItBreaks() {
        FakePort port = port(config(true, true));
        port.inHand = 0;
        port.core.request(A, 10, true);
        port.now += 100;
        port.core.request(B, 10, true);
        port.log.clear();
        // The second (speed 1) makes 0.125 a tick: full after 8 ticks.
        for (int i = 0; i < 8; i++) port.core.tick();
        assertTrue(port.log.contains("HOLD 3"), port.log.toString());
        assertTrue(port.core.holding());
        port.log.clear();
        port.air.add(A);
        port.core.tick();
        assertTrue(port.log.contains("RELEASE"), port.log.toString());
        assertFalse(port.core.holding());
        assertNull(port.core.secondPos());
    }

    @Test
    void instantKeepsFullProgressOnAirAndStopsAsSoonAsTheBlockIsBack() {
        FakePort port = port(config(true, false));
        port.core.request(A, 10, true);
        for (int i = 0; i < 4; i++) port.core.tick();
        port.air.add(A);
        port.log.clear();
        port.core.tick();
        port.core.tick();
        assertEquals(List.of(), port.log, "nothing to break while it is air");
        assertTrue(port.core.primaryBroken());
        assertEquals(1f, port.core.primaryProgress());
        port.air.remove(A);
        port.core.tick();
        assertEquals(List.of("STOP 1"), port.log, "the rebreak is one STOP, no new START");
    }

    @Test
    void withoutInstantABrokenBlockStartsOverAfterTheCooldown() {
        FakePort port = port(config(false, false));
        port.core.request(A, 10, true);
        for (int i = 0; i < 4; i++) port.core.tick();
        port.air.add(A);
        port.core.tick();
        port.air.remove(A);
        port.log.clear();
        port.core.tick();
        assertEquals(List.of(), port.log, "cooldown after the STOP");
        port.now += GrimMineCore.COOLDOWN_MS;
        port.core.tick();
        assertEquals(List.of("START 1", "FAKE"), port.log);
    }

    @Test
    void stopsThatNeverBreakRestartTheMineAfterRetryTicks() {
        FakePort port = port(config(false, false));
        port.core.request(A, 10, true);
        for (int i = 0; i < 4 + 10; i++) port.core.tick();
        assertEquals(11, port.log.stream().filter("STOP 1"::equals).count());
        assertEquals(0f, port.core.primaryProgress(), "reset after the eleventh STOP");
    }

    @Test
    void aLowerPriorityCannotTakeAMineInProgress() {
        FakePort port = port(config(true, false));
        port.core.request(A, 10, true);
        assertFalse(port.core.request(B, 5, false));
        assertEquals(A, port.core.primaryPos());
        assertTrue(port.core.request(B, 10, false), "an equal priority replaces it");
        assertEquals(B, port.core.primaryPos());
    }

    @Test
    void usingAnItemPausesTheStop() {
        FakePort port = port(config(true, false));
        port.core.request(A, 10, true);
        port.using = true;
        for (int i = 0; i < 6; i++) port.core.tick();
        assertFalse(port.log.contains("STOP 1"));
        port.using = false;
        port.core.tick();
        assertTrue(port.log.contains("STOP 1"));
    }

    @Test
    void unbreakableAndUnselectedBlocksAreRefused() {
        FakePort port = port(config(true, true));
        port.unbreakable.add(A);
        port.unselected.add(B);
        assertFalse(port.core.request(A, 10, true));
        assertFalse(port.core.request(B, 10, true));
        assertEquals(List.of(), port.log);
        assertFalse(port.core.busy());
    }

    @Test
    void disableReleasesTheHoldAndForgetsBothMines() {
        FakePort port = port(config(true, true));
        port.inHand = 0;
        port.core.request(A, 10, true);
        for (int i = 0; i < 8; i++) port.core.tick();
        port.core.disable();
        assertTrue(port.log.contains("RELEASE"));
        assertNull(port.core.primaryPos());
        assertNull(port.core.secondPos());
        assertFalse(port.core.busy());
    }

    @Test
    void aStartOnAirMakesNoSecond() {
        FakePort port = port(config(true, true));
        port.air.add(A);
        assertTrue(port.core.request(A, 10, true));
        assertEquals(List.of("START 1", "FAKE", "STOP 1"), port.log);
        assertNull(port.core.secondPos(), "the server keeps no delayed destroy for a STOP on air");
    }

    @Test
    void aSecondWhoseToolLeftTheHandHoldsAgainAndEndsAfterMiningTicks() {
        FakePort port = port(config(true, true));
        port.inHand = 0; // the fake hold never puts the tool in hand: as if another module swapped it away
        port.core.request(A, 10, true);
        port.now += 100;
        port.core.request(B, 10, true);
        for (int i = 0; i < 20; i++) port.core.tick();
        assertNull(port.core.secondPos(), "MiningTicks still ends the second");
        assertFalse(port.core.holding());
        assertTrue(port.log.stream().filter("HOLD 3"::equals).count() > 1, "it held again: " + port.log);
    }

    @Test
    void anAutomaticRequestOnTheSecondLeavesThePrimary() {
        FakePort port = port(config(true, true));
        port.core.request(A, 10, true);
        port.now += GrimMineCore.COOLDOWN_MS + 20;
        port.core.request(B, 10, true);
        assertEquals(B, port.core.primaryPos());
        assertEquals(A, port.core.secondPos());
        assertTrue(port.core.request(A, 10, false));
        assertEquals(B, port.core.primaryPos(), "A is the server's delayed destroy already");
    }
    @Test
    void busyOnlyWhileAPrimaryApartFromTheSecondStillStands() {
        FakePort port = port(config(true, true));
        port.core.request(A, 0, false);
        assertFalse(port.core.busy(), "A is the server's own delayed destroy: AutoMine may add the primary");
        port.now += GrimMineCore.COOLDOWN_MS + 20;
        port.core.request(B, 0, false);
        assertTrue(port.core.busy(), "B is being mined beside the second");
        port.air.add(B);
        port.core.tick();
        assertTrue(port.core.primaryBroken());
        assertFalse(port.core.busy(), "the broken primary InstantMine keeps is no mine: AutoMine picks again");
    }

    @Test
    void anInstantBlockGetsOnlyTheStartAndTheNextBlockNeedsNoCooldown() {
        FakePort port = port(config(true, true));
        port.perTick = 2f; // the held tool breaks it on the START
        port.answering = false;
        port.core.request(A, 10, true);
        assertEquals(List.of("START 1", "FAKE"), port.log, "no STOP: nothing for Grim's break delay to measure");
        assertNull(port.core.secondPos());
        port.log.clear();
        port.core.tick();
        port.core.tick();
        assertEquals(List.of(), port.log, "no STOP while the START's answer is on its way");
        port.air.add(A);
        port.acked = port.sequence;
        port.core.tick();
        assertEquals(List.of(), port.log);
        port.now += 50;
        assertTrue(port.core.request(B, 10, true));
        assertEquals(List.of("START 2", "FAKE"), port.log, "the next block starts on the next tick");
    }

    @Test
    void anInstantStartThatDidNotBreakGetsTheUsualStopAfterTheAnswer() {
        FakePort port = port(config(true, true));
        port.perTick = 2f;
        port.answering = false;
        port.core.request(A, 10, true);
        port.core.tick();
        port.log.clear();
        port.acked = port.sequence;
        port.core.tick();
        assertEquals(List.of("STOP 1"), port.log, "answered and still standing: the STOP breaks it");
    }

    @Test
    void anInstantBlockWaitsForTheLandingInsteadOfAStartThatIsNotInstant() {
        FakePort port = port(config(true, true));
        port.perTick = 2f; // 0.4 a tick off the ground
        port.answering = false;
        port.ground = false;
        assertTrue(port.core.request(A, 10, true));
        port.core.tick();
        assertEquals(List.of(), port.log, "falling: the START waits");
        port.ground = true;
        port.core.tick();
        assertEquals(List.of("START 1", "FAKE"), port.log);
    }

    @Test
    void aToolNotInHandTakesTheUsualPathEvenOnAnInstantBlock() {
        FakePort port = port(config(true, true));
        port.perTick = 2f;
        port.inHand = 0;
        port.core.request(A, 10, true);
        assertEquals(List.of("START 1", "FAKE", "STOP 1"), port.log);
    }

    @Test
    void anAnsweredStopThatDidNotBreakIsSentAgain() {
        FakePort port = port(config(true, false));
        port.perTick = 0.5f; // done after one step (speed 0.5), not on the START
        port.answering = false;
        port.core.request(A, 10, true);
        port.core.tick();
        port.core.tick();
        assertEquals(List.of("START 1", "FAKE", "STOP 1"), port.log);
        port.log.clear();
        port.core.tick();
        assertEquals(List.of(), port.log);
        port.acked = port.sequence;
        port.core.tick();
        assertEquals(List.of("STOP 1"), port.log, "answered and still standing: the STOP is sent again");
    }

    @Test
    void aStopWithNoAnswerIsSentAgainAfterAckWaitTicks() {
        FakePort port = port(config(true, false));
        port.perTick = 0.5f;
        port.answering = false;
        port.core.request(A, 10, true);
        port.core.tick();
        assertTrue(port.log.contains("STOP 1"));
        port.log.clear();
        for (int i = 0; i < GrimMineCore.ACK_WAIT_TICKS; i++) port.core.tick();
        assertEquals(List.of(), port.log);
        port.core.tick();
        assertEquals(List.of("STOP 1"), port.log);
    }
}
