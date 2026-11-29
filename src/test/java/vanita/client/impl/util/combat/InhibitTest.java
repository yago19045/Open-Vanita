package vanita.client.impl.util.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InhibitTest {
    private static final long WINDOW = 100L;

    @Test
    void aNewCrystalIsAllowed() {
        assertTrue(new Inhibit().allows(7, 0L, WINDOW));
    }

    @Test
    void waitsTheWindowBetweenHits() {
        Inhibit inhibit = new Inhibit();
        inhibit.hit(7, 1000L);
        assertFalse(inhibit.allows(7, 1099L, WINDOW));
        assertTrue(inhibit.allows(7, 1100L, WINDOW));
        assertTrue(inhibit.allows(8, 1000L, WINDOW));
    }

    @Test
    void givesUpAfterThreeHits() {
        Inhibit inhibit = new Inhibit();
        inhibit.hit(7, 0L);
        inhibit.hit(7, 200L);
        assertTrue(inhibit.allows(7, 400L, WINDOW));
        inhibit.hit(7, 400L);
        assertFalse(inhibit.allows(7, 1_000_000L, WINDOW));
    }

    @Test
    void recentlyHitLastsTheWindow() {
        Inhibit inhibit = new Inhibit();
        assertFalse(inhibit.recentlyHit(7, 0L, WINDOW));
        inhibit.hit(7, 1000L);
        assertTrue(inhibit.recentlyHit(7, 1099L, WINDOW));
        assertFalse(inhibit.recentlyHit(7, 1100L, WINDOW));
    }

    @Test
    void retainDropsGoneIdsOnlyAfterTheWindow() {
        Inhibit inhibit = new Inhibit();
        for (int i = 0; i < Inhibit.MAX_HITS; i++) {
            inhibit.hit(1, 1000L); // alive
            inhibit.hit(2, 1000L); // gone, hit long ago
            inhibit.hit(3, 1150L); // gone, hit within the window: a predicted ID not spawned yet
        }
        inhibit.retain(id -> id == 1, 1200L, WINDOW);
        assertFalse(inhibit.allows(1, 5000L, WINDOW));
        assertTrue(inhibit.allows(2, 1200L, WINDOW));
        assertFalse(inhibit.allows(3, 5000L, WINDOW));
    }

    @Test
    void clearForgetsEverything() {
        Inhibit inhibit = new Inhibit();
        for (int i = 0; i < Inhibit.MAX_HITS; i++) inhibit.hit(7, 0L);
        inhibit.clear();
        assertTrue(inhibit.allows(7, 0L, WINDOW));
    }
}
