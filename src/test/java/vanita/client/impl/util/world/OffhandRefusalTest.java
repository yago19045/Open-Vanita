package vanita.client.impl.util.world;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OffhandRefusalTest {
    @BeforeEach
    void clear() {
        OffhandRefusal.reset();
    }

    @Test
    void allowedWithoutRefusal() {
        assertTrue(OffhandRefusal.allowed(1_000L));
        OffhandRefusal.sent(1_000L);
        assertTrue(OffhandRefusal.allowed(1_050L));
    }

    @Test
    void resyncRightAfterSequencePausesForASecond() {
        OffhandRefusal.sent(1_000L);
        OffhandRefusal.resync(1_030L);
        assertFalse(OffhandRefusal.allowed(1_031L));
        assertFalse(OffhandRefusal.allowed(2_029L));
        assertTrue(OffhandRefusal.allowed(2_030L));
    }

    @Test
    void resyncLongAfterSequenceIsIgnored() {
        OffhandRefusal.sent(1_000L);
        OffhandRefusal.resync(1_000L + OffhandRefusal.WINDOW_MS + 1);
        assertTrue(OffhandRefusal.allowed(1_500L));
    }

    @Test
    void resyncWithNoSequenceIsIgnored() {
        OffhandRefusal.resync(5_000L);
        assertTrue(OffhandRefusal.allowed(5_001L));
    }
}
