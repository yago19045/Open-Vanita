package vanita.client.impl.util.render.chams;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static vanita.client.impl.util.render.chams.ChamsTarget.*;

class ChamsRulesTest {
    private static final Map<ChamsTarget, Double> RANGES = Map.of(
            PLAYER, sq(64), HOSTILE, sq(32), ANIMAL, sq(16), CRYSTAL, sq(8));

    private static ChamsRules rules(boolean fade, double fadeRadius) {
        return new ChamsRules(EnumSet.allOf(ChamsTarget.class), RANGES, fade, fadeRadius);
    }

    private static double sq(double distance) {
        return distance * distance;
    }

    @Test
    void eachTargetUsesItsOwnRangeAndTheLimitIsInside() {
        ChamsRules rules = rules(false, 75);
        assertEquals(1f, rules.fade(PLAYER, sq(64)));
        assertEquals(0f, rules.fade(PLAYER, sq(64.01)));
        assertEquals(1f, rules.fade(HOSTILE, sq(32)));
        assertEquals(0f, rules.fade(HOSTILE, sq(32.01)));
        assertEquals(1f, rules.fade(ANIMAL, sq(16)));
        assertEquals(0f, rules.fade(ANIMAL, sq(16.01)));
        assertEquals(1f, rules.fade(CRYSTAL, sq(8)));
        assertEquals(0f, rules.fade(CRYSTAL, sq(8.01)));
        assertTrue(rules.accepts(PLAYER, sq(64)));
        assertFalse(rules.accepts(PLAYER, sq(64.01)));
        assertFalse(rules.accepts(null, 0));
        assertEquals(0f, rules.fade(null, 0));
    }

    @Test
    void disabledTargetGetsNothing() {
        ChamsRules rules = new ChamsRules(EnumSet.of(PLAYER), RANGES, false, 75);
        assertEquals(0f, rules.fade(HOSTILE, 0));
        assertFalse(rules.accepts(HOSTILE, 0));
        assertEquals(0f, rules.fade(SELF, 0));
        assertEquals(1f, rules.fade(PLAYER, 0));
    }

    @Test
    void selfHasNoRangeAndNeverFades() {
        ChamsRules rules = rules(true, 0);
        assertTrue(rules.accepts(SELF, sq(1000)));
        assertEquals(1f, rules.fade(SELF, sq(1000)));
        assertEquals(1f, rules.fade(SELF, 0));
    }

    @Test
    void fadeStartsAtFadeRadiusPercentOfTheRange() {
        // PLAYER range 64, FadeRadius 75: full up to 48, then linear down to 0 at 64.
        ChamsRules rules = rules(true, 75);
        assertEquals(1f, rules.fade(PLAYER, sq(30)), 1e-6f);
        assertEquals(1f, rules.fade(PLAYER, sq(48)), 1e-6f);
        assertEquals(0.5f, rules.fade(PLAYER, sq(56)), 1e-6f);
        assertEquals(0.25f, rules.fade(PLAYER, sq(60)), 1e-6f);
        assertEquals(0f, rules.fade(PLAYER, sq(64)), 1e-6f);
    }

    @Test
    void fadeRadiusZeroFadesFromTheCamera() {
        ChamsRules rules = rules(true, 0);
        assertEquals(1f, rules.fade(PLAYER, 0), 1e-6f);
        assertEquals(0.75f, rules.fade(PLAYER, sq(16)), 1e-6f);
        assertEquals(0.5f, rules.fade(PLAYER, sq(32)), 1e-6f);
    }

    @Test
    void fadeRadiusHundredKeepsFullOpacity() {
        ChamsRules rules = rules(true, 100);
        assertEquals(1f, rules.fade(PLAYER, sq(63.9)));
        assertEquals(1f, rules.fade(PLAYER, sq(64)));
        assertEquals(0f, rules.fade(PLAYER, sq(65)));
    }

    @Test
    void fadeOffIsAlwaysOne() {
        ChamsRules rules = rules(false, 75);
        assertEquals(1f, rules.fade(PLAYER, sq(60)));
        assertEquals(1f, rules.fade(PLAYER, sq(63)));
    }

    @Test
    void recordKeepsImmutableCopies() {
        EnumSet<ChamsTarget> enabled = EnumSet.of(PLAYER);
        EnumMap<ChamsTarget, Double> ranges = new EnumMap<>(ChamsTarget.class);
        ranges.put(PLAYER, sq(10));
        ChamsRules rules = new ChamsRules(enabled, ranges, false, 75);
        enabled.add(HOSTILE);
        ranges.put(PLAYER, sq(100));
        assertFalse(rules.accepts(HOSTILE, 0));
        assertFalse(rules.accepts(PLAYER, sq(50)));
        assertThrows(UnsupportedOperationException.class, () -> rules.enabled().add(ANIMAL));
        assertThrows(UnsupportedOperationException.class, () -> rules.rangeSq().put(ANIMAL, 1.0));
    }

    @Test
    void cullingHidesOnlyEnabledTargetsPastTheirRange() {
        ChamsRules rules = new ChamsRules(EnumSet.of(PLAYER, SELF), RANGES, false, 75);
        assertFalse(rules.culls(PLAYER, sq(64)));
        assertTrue(rules.culls(PLAYER, sq(64.01)));
        assertFalse(rules.culls(HOSTILE, sq(1000)));
        assertFalse(rules.culls(SELF, sq(1000)));
        assertFalse(rules.culls(null, sq(1000)));
    }
}
