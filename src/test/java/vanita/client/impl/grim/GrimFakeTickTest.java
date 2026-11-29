package vanita.client.impl.grim;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import vanita.client.impl.grim.GrimFakeTick.Step;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrimFakeTickTest {

    @AfterEach
    void tearDown() {
        GrimFakeTick.stop();
    }

    @Test
    void unarmedItDoesNothing() {
        assertEquals(Step.NONE, GrimFakeTick.next(true));
        assertFalse(GrimFakeTick.withholds());
    }

    @Test
    void aRoundHoldsOneTickThenSendsTheFake() {
        GrimFakeTick.arm(1);
        assertEquals(Step.WITHHOLD, GrimFakeTick.next(true));
        assertTrue(GrimFakeTick.withholds());
        assertEquals(Step.FAKE, GrimFakeTick.next(true));
        assertFalse(GrimFakeTick.withholds());
        assertEquals(0, GrimFakeTick.rounds());
        for (int i = 0; i < 3 * GrimFakeTick.GAP; i++) assertEquals(Step.NONE, GrimFakeTick.next(true));
    }

    @Test
    void movingDuringTheHeldTickAbortsAndTriesAgain() {
        GrimFakeTick.arm(1);
        assertEquals(Step.WITHHOLD, GrimFakeTick.next(true));
        assertEquals(Step.ABORT, GrimFakeTick.next(false));
        assertFalse(GrimFakeTick.withholds());
        assertEquals(1, GrimFakeTick.rounds());
        for (int i = 0; i < GrimFakeTick.GAP; i++) assertEquals(Step.NONE, GrimFakeTick.next(true));
        assertEquals(Step.WITHHOLD, GrimFakeTick.next(true));
    }

    @Test
    void itWaitsForThePlayerToStandStill() {
        GrimFakeTick.arm(1);
        for (int i = 0; i < 3; i++) assertEquals(Step.NONE, GrimFakeTick.next(false));
        assertFalse(GrimFakeTick.withholds());
        assertEquals(Step.WITHHOLD, GrimFakeTick.next(true));
    }

    @Test
    void roundsAreGapTicksApart() {
        GrimFakeTick.arm(2);
        assertEquals(Step.WITHHOLD, GrimFakeTick.next(true));
        assertEquals(Step.FAKE, GrimFakeTick.next(true));
        for (int i = 0; i < GrimFakeTick.GAP; i++) assertEquals(Step.NONE, GrimFakeTick.next(true));
        assertEquals(Step.WITHHOLD, GrimFakeTick.next(true));
        assertEquals(Step.FAKE, GrimFakeTick.next(true));
        assertEquals(0, GrimFakeTick.rounds());
    }

    @Test
    void stopEndsAHeldTick() {
        GrimFakeTick.arm(3);
        assertEquals(Step.WITHHOLD, GrimFakeTick.next(true));
        GrimFakeTick.stop();
        assertFalse(GrimFakeTick.withholds());
        assertEquals(0, GrimFakeTick.rounds());
        assertEquals(Step.NONE, GrimFakeTick.next(true));
    }
}
