package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VelocityGuardTest {

    @Test
    void allowsFromTheStart() {
        assertTrue(new VelocityGuard().allows(0, 100));
    }

    @Test
    void waitsTheDelayAfterASetback() {
        VelocityGuard guard = new VelocityGuard();
        guard.onSetback(1000, 0);
        assertFalse(guard.allows(1099, 100));
        assertTrue(guard.allows(1100, 100));
    }

    @Test
    void aSetbackRightAfterACancelBacksOff() {
        VelocityGuard guard = new VelocityGuard();
        guard.onCancel(1000);
        guard.onSetback(1500, 2000);
        assertTrue(guard.backingOff(3499));
        assertFalse(guard.allows(3499, 0));
        assertTrue(guard.allows(3500, 0));
    }

    @Test
    void aSetbackLongAfterTheCancelDoesNotBackOff() {
        VelocityGuard guard = new VelocityGuard();
        guard.onCancel(1000);
        guard.onSetback(1000 + VelocityGuard.BLAME_WINDOW_MS + 1, 2000);
        assertFalse(guard.backingOff(2500));
    }

    @Test
    void zeroBackoffTurnsItOff() {
        VelocityGuard guard = new VelocityGuard();
        guard.onCancel(1000);
        guard.onSetback(1200, 0);
        assertFalse(guard.backingOff(1200));
        assertTrue(guard.allows(1200, 0));
    }

    @Test
    void resetForgetsEverything() {
        VelocityGuard guard = new VelocityGuard();
        guard.onCancel(1000);
        guard.onSetback(1100, 5000);
        guard.reset();
        assertTrue(guard.allows(1100, 100));
    }
}
