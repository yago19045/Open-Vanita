package vanita.client.impl.modules.categories.player;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpeedmineTimingTest {

    @Test
    void aClearedTimerHasLongElapsedAndAResetOneStartsOver() {
        AtomicLong now = new AtomicLong(10_000);
        SpeedmineTimer timer = new SpeedmineTimer(now::get);
        assertTrue(timer.hasElapsed(5_000));
        timer.reset();
        assertFalse(timer.hasElapsed(100));
        now.addAndGet(100);
        assertTrue(timer.hasElapsed(100));
        timer.clear();
        assertTrue(timer.hasElapsed(5_000));
    }

    @Test
    void secondsAreCountedInMillisecondsAndElapsedAndResetResetsOnlyOnce() {
        AtomicLong now = new AtomicLong(10_000);
        SpeedmineTimer timer = new SpeedmineTimer(now::get);
        timer.reset();
        now.addAndGet(250);
        assertFalse(timer.hasElapsedSeconds(0.3));
        assertTrue(timer.hasElapsedSeconds(0.25));
        assertTrue(timer.hasElapsedAndReset(200));
        assertFalse(timer.hasElapsedAndReset(200));
    }

    @Test
    void aTaskWithDelayOneRunsOnTheSecondPassAfterTheOneThatQueuedIt() {
        SpeedmineTasks tasks = new SpeedmineTasks();
        List<String> ran = new ArrayList<>();
        tasks.schedule(() -> ran.add("one"), 1);
        tasks.schedule(() -> ran.add("two"), 2);
        tasks.run();
        tasks.run();
        assertTrue(ran.isEmpty());
        tasks.run();
        assertEquals(List.of("one"), ran);
        tasks.run();
        assertEquals(List.of("one", "two"), ran);
    }

    @Test
    void aTaskQueuedByATaskWaitsForTheNextPass() {
        SpeedmineTasks tasks = new SpeedmineTasks();
        List<String> ran = new ArrayList<>();
        tasks.schedule(() -> tasks.schedule(() -> ran.add("inner"), -1), -1);
        tasks.run();
        assertTrue(ran.isEmpty());
        tasks.run();
        assertEquals(List.of("inner"), ran);
    }

    @Test
    void drainRunsEveryTaskAtOnce() {
        SpeedmineTasks tasks = new SpeedmineTasks();
        List<String> ran = new ArrayList<>();
        tasks.schedule(() -> ran.add("a"), 5);
        tasks.drain();
        assertEquals(List.of("a"), ran);
        tasks.run();
        assertEquals(List.of("a"), ran);
    }

    @Test
    void tickRateAveragesTheTimePacketsAndRoundsNearlyFullToTwenty() {
        SpeedmineTickRate rate = new SpeedmineTickRate();
        assertEquals(1f, rate.scale());
        rate.onTimePacket(1_000);
        assertEquals(1f, rate.scale());
        // 2 s for 20 ticks: 10 TPS.
        rate.onTimePacket(3_000);
        assertEquals(0.5f, rate.scale(), 1e-6f);
        rate.onTimePacket(4_000);
        assertEquals(0.75f, rate.scale(), 1e-6f);
        rate.reset();
        for (int i = 0; i <= 30; i++) rate.onTimePacket(10_000 + i * 1_002L);
        assertEquals(1f, rate.scale());
    }

    @Test
    void tickRateKeepsTheLastTwentyOneSamples() {
        SpeedmineTickRate rate = new SpeedmineTickRate();
        long t = 1_000;
        rate.onTimePacket(t);
        for (int i = 0; i < 25; i++) rate.onTimePacket(t += 2_000);
        for (int i = 0; i < 21; i++) rate.onTimePacket(t += 1_000);
        assertEquals(1f, rate.scale());
    }
}
