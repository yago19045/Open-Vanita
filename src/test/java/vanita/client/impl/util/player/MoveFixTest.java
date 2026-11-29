package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MoveFixTest {

    @Test
    void theRealYawCloseToTheAimMovesWithTheAim() {
        assertEquals(30f, MoveFix.snap(30f, 40f), 1e-4);
        assertEquals(30f, MoveFix.snap(30f, 10f), 1e-4);
    }

    @Test
    void theAimIsTurnedByTheClosestMultipleOf45() {
        assertEquals(120f, MoveFix.snap(30f, 110f), 1e-4);
        assertEquals(300f, MoveFix.snap(30f, -50f), 1e-4);
        assertEquals(210f, MoveFix.snap(30f, 200f), 1e-4);
    }

    @Test
    void anUnboundedRealYawSnapsTheSame() {
        assertEquals(120f, MoveFix.snap(30f, 110f + 720f), 1e-4);
    }

    @Test
    void sprintStopsOnlyWhenTheMoveIsTurned() {
        assertFalse(MoveFix.sideways(30f, 30f));
        assertFalse(MoveFix.sideways(390f, 30f));
        assertTrue(MoveFix.sideways(75f, 30f));
    }
}
