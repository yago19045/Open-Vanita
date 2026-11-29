package vanita.client.impl.modules.categories.player;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpeedmineTrackerTest {
    private static final BlockPos POS = new BlockPos(4, 64, 4);

    @Test
    void theRebreakWatchStartsOnceAndWaitsForTheDelay() {
        AtomicLong now = new AtomicLong(1_000);
        SpeedmineRebreakTracker tracker = new SpeedmineRebreakTracker(new SpeedmineTimer(now::get));
        assertFalse(tracker.delayElapsed(0));
        tracker.start(POS);
        assertTrue(tracker.tracks(POS));
        now.addAndGet(500);
        // A second STOP does not restart the wait.
        tracker.start(POS);
        now.addAndGet(300);
        assertTrue(tracker.delayElapsed(750));
    }

    @Test
    void theWatchEndsWhenTheBlockGoesOrTheTargetChanges() {
        SpeedmineRebreakTracker tracker = new SpeedmineRebreakTracker();
        tracker.start(POS);
        tracker.validate(p -> true, POS);
        assertTrue(tracker.tracks(POS));
        tracker.validate(p -> true, POS.above());
        assertFalse(tracker.tracks(POS));

        tracker.start(POS);
        tracker.validate(p -> false, POS);
        assertFalse(tracker.tracks(POS));
    }

    @Test
    void airFromTheServerOrADropInTheBlockEndsTheWatch() {
        SpeedmineRebreakTracker tracker = new SpeedmineRebreakTracker();
        tracker.start(POS);
        tracker.onAir(POS.below());
        assertTrue(tracker.tracks(POS));
        tracker.onAir(POS);
        assertFalse(tracker.tracks(POS));

        tracker.start(POS);
        tracker.onEntity(new Vec3(9, 64.5, 9));
        assertTrue(tracker.tracks(POS));
        tracker.onEntity(new Vec3(4.5, 64.2, 4.5));
        assertFalse(tracker.tracks(POS));
    }

    @Test
    void extraTargetProgressIsClampedAndBreaksAreKeptFor200Ms() {
        SpeedmineExtraBreak.Target target = new SpeedmineExtraBreak.Target(POS);
        target.addProgress(0.7f);
        target.addProgress(0.7f);
        assertEquals(1f, target.clampedProgress());

        AtomicLong now = new AtomicLong(1_000);
        SpeedmineExtraBreak.Tracker tracker = new SpeedmineExtraBreak.Tracker(now::get);
        tracker.track(POS, null);
        now.addAndGet(199);
        tracker.prune();
        assertTrue(tracker.tracked(POS));
        now.addAndGet(1);
        tracker.prune();
        assertFalse(tracker.tracked(POS));
    }
}
