package vanita.client.impl.util.combat;

import org.junit.jupiter.api.Test;
import vanita.client.impl.util.combat.TotemRules.Kind;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TotemRulesTest {

    @Test
    void dangerAlwaysWantsATotem() {
        assertEquals(Kind.Totem, TotemRules.pick(true, true, Kind.Crystal, true, true, true));
        assertEquals(Kind.Totem, TotemRules.pick(true, false, Kind.Gapple, true, true, true));
    }

    @Test
    void gappleBindBeatsTheModeOutOfDanger() {
        assertEquals(Kind.Gapple, TotemRules.pick(false, true, Kind.Crystal, true, true, true));
    }

    @Test
    void theModeItemOutOfDanger() {
        assertEquals(Kind.Crystal, TotemRules.pick(false, false, Kind.Crystal, true, true, true));
        assertEquals(Kind.Gapple, TotemRules.pick(false, false, Kind.Gapple, false, false, true));
        assertEquals(Kind.Totem, TotemRules.pick(false, false, Kind.Totem, true, false, false));
    }

    @Test
    void aMissingItemFallsBackToATotem() {
        assertEquals(Kind.Totem, TotemRules.pick(false, false, Kind.Crystal, true, false, true));
        assertEquals(Kind.Totem, TotemRules.pick(false, true, Kind.Crystal, true, true, false));
    }

    @Test
    void noTotemInDangerKeepsTheModeItem() {
        assertEquals(Kind.Crystal, TotemRules.pick(true, false, Kind.Crystal, false, true, true));
        assertEquals(Kind.Gapple, TotemRules.pick(true, false, Kind.Gapple, false, true, true));
        assertNull(TotemRules.pick(true, false, Kind.Crystal, false, false, true));
    }

    @Test
    void noTotemLeavesTheOffhandAlone() {
        assertNull(TotemRules.pick(false, false, Kind.Crystal, false, false, true));
        assertNull(TotemRules.pick(false, false, Kind.Totem, false, true, true));
    }

    @Test
    void fallDamageIsVanillaCalculateFallDamage() {
        assertEquals(0f, TotemRules.fallDamage(3.0, 3.0, 1.0));
        assertEquals(0f, TotemRules.fallDamage(3.5, 3.0, 1.0));
        assertEquals(1f, TotemRules.fallDamage(4.0, 3.0, 1.0));
        assertEquals(20f, TotemRules.fallDamage(23.0, 3.0, 1.0));
        assertEquals(3f, TotemRules.fallDamage(10.0, 3.0, 0.5));
        assertEquals(0f, TotemRules.fallDamage(1.0, 3.0, 1.0));
    }

    @Test
    void wallDamageIsTenTimesTheSpeedMinusThree() {
        assertEquals(0f, TotemRules.wallDamage(0.2), 1e-6);
        assertEquals(0f, TotemRules.wallDamage(0.3), 1e-6);
        assertEquals(7f, TotemRules.wallDamage(1.0), 1e-6);
        assertEquals(22f, TotemRules.wallDamage(2.5), 1e-6);
    }

    @Test
    void absorptionDoesNotLiftYouOutOfLowHealth() {
        // The fight log: 2.2 health and 8 absorption after a pop, SafeHealth 8.
        assertTrue(TotemRules.lowHealth(2.2f, 8f));
        assertTrue(TotemRules.lowHealth(8f, 8f));
        assertFalse(TotemRules.lowHealth(8.5f, 8f));
    }

    @Test
    void onlyATotemStopsTheUse() {
        assertTrue(TotemRules.stopUseFirst(TotemRules.Kind.Totem, true));
        assertFalse(TotemRules.stopUseFirst(TotemRules.Kind.Totem, false));
        assertFalse(TotemRules.stopUseFirst(TotemRules.Kind.Crystal, true));
        assertFalse(TotemRules.stopUseFirst(TotemRules.Kind.Gapple, true));
    }

    @Test
    void lethalIsAtOrOverTheHealth() {
        assertTrue(TotemRules.lethal(20f, 20f));
        assertTrue(TotemRules.lethal(25f, 20f));
        assertFalse(TotemRules.lethal(19.9f, 20f));
    }
}
