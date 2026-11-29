package vanita.client.impl.modules.categories.combat;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.categories.combat.MainHandRules.Input;
import vanita.client.impl.modules.categories.combat.MainHandRules.Step;
import vanita.client.impl.modules.categories.combat.MainHandRules.Want;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MainHandRulesTest {
    /** Totem, TotemGap and Always on, out of danger, nothing held down, on another slot, not in chorus mode. */
    private static Input base() {
        return new Input(false, true, false, false, true, true, false, false, false, false, false);
    }

    @Test
    void outOfDangerTheSlotKeepsATotemAndTheOldSlotComesBack() {
        Step step = MainHandRules.decide(base());
        assertEquals(Want.TOTEM, step.want());
        assertTrue(step.switchBack());
        assertFalse(step.selectSlot());
        assertFalse(step.gapMode());
    }

    @Test
    void inDangerTheTotemSlotIsSelected() {
        Input in = base();
        Step step = MainHandRules.decide(new Input(true, in.totem(), in.chorus(), in.useDown(), in.totemGap(), in.always(),
                in.onSlot(), in.toolGap(), in.mainIsTotem(), in.interactTarget(), in.gapMode()));
        assertEquals(Want.TOTEM, step.want());
        assertTrue(step.selectSlot());
        assertFalse(step.switchBack(), "no switch back while in danger");
    }

    @Test
    void holdingUseOnTheTotemSlotPutsAGappleThere() {
        Step step = MainHandRules.decide(new Input(false, true, false, true, true, true, true, false, true, false, false));
        assertEquals(Want.GAPPLE, step.want());
        assertTrue(step.gapMode());
    }

    @Test
    void alwaysOffKeepsTheTotemInDanger() {
        Step step = MainHandRules.decide(new Input(true, true, false, true, true, false, true, false, true, false, false));
        assertEquals(Want.TOTEM, step.want());
        assertFalse(step.gapMode());
        Step always = MainHandRules.decide(new Input(true, true, false, true, true, true, true, false, true, false, false));
        assertEquals(Want.GAPPLE, always.want(), "Always eats even in danger");
    }

    @Test
    void useOnAChestOpensItNoGapple() {
        Step step = MainHandRules.decide(new Input(false, true, false, true, true, true, true, false, true, true, false));
        assertNull(step.want());
    }

    @Test
    void swordGapSelectsAHotbarGapple() {
        Step step = MainHandRules.decide(new Input(false, true, false, true, true, true, false, true, false, false, false));
        assertTrue(step.selectGap());
        assertNull(step.want());
    }

    @Test
    void leavingGapModeBringsTheTotemBack() {
        Step step = MainHandRules.decide(new Input(false, true, false, true, true, true, false, true, false, false, true));
        assertEquals(Want.TOTEM, step.want());
        assertFalse(step.gapMode());
    }

    @Test
    void chorusModeWantsChorusAndSelectsTheSlot() {
        Step step = MainHandRules.decide(new Input(true, true, true, false, true, true, false, false, false, false, false));
        assertEquals(Want.CHORUS, step.want());
        assertTrue(step.selectSlot());
        assertFalse(step.switchBack());
    }

    @Test
    void crappleOnlyWithAbsorptionOrNoEnchantedApple() {
        assertEquals(Want.GAPPLE, MainHandRules.gapple(false, true, true, false));
        assertEquals(Want.GAPPLE, MainHandRules.gapple(true, true, true, false));
        assertEquals(Want.CRAPPLE, MainHandRules.gapple(true, true, true, true));
        assertEquals(Want.CRAPPLE, MainHandRules.gapple(true, true, false, false));
        assertEquals(Want.GAPPLE, MainHandRules.gapple(true, false, false, true));
    }

    @Test
    void dangerIsHealthLethalCrystalOrFall() {
        assertTrue(MainHandRules.danger(14, 14, false, 0, false, false));
        assertFalse(MainHandRules.danger(20, 14, false, 10, false, false));
        assertTrue(MainHandRules.danger(20, 14, true, 6, false, false));
        assertFalse(MainHandRules.danger(20, 14, true, 5, false, false));
        assertTrue(MainHandRules.danger(20, 14, false, 0, true, true));
        assertFalse(MainHandRules.danger(20, 14, false, 0, false, true));
    }

    @Test
    void theItemOnlyComesFromTheMainInventorySoTheHotbarStaysInPlace() {
        boolean[] holds = new boolean[36];
        holds[3] = true;
        assertEquals(-1, MainHandRules.source(holds, 9), "a gapple in hotbar slot 4 stays there");
        holds[12] = true;
        holds[30] = true;
        assertEquals(30, MainHandRules.source(holds, 9));
    }

    @Test
    void gapSwitchSelectsTheHotbarAppleWhileUseIsHeldOnTheTotemSlot() {
        assertEquals(MainHandRules.GapSwitch.SELECT, MainHandRules.gapSwitch(true, true, true, false, false, true, true, true, false));
        assertEquals(MainHandRules.GapSwitch.NONE, MainHandRules.gapSwitch(true, true, true, false, false, true, true, false, false),
                "in danger only with Always");
        assertEquals(MainHandRules.GapSwitch.NONE, MainHandRules.gapSwitch(true, true, true, false, false, false, false, true, false),
                "no apple in the hotbar");
        assertEquals(MainHandRules.GapSwitch.NONE, MainHandRules.gapSwitch(true, true, false, false, false, true, false, true, false),
                "not on the totem slot");
        assertEquals(MainHandRules.GapSwitch.NONE, MainHandRules.gapSwitch(false, true, true, false, false, true, false, true, false));
    }

    @Test
    void gapSwitchKeepsTheAppleUntilUseIsLetGo() {
        assertEquals(MainHandRules.GapSwitch.KEEP, MainHandRules.gapSwitch(true, true, false, true, true, true, true, true, false));
        assertEquals(MainHandRules.GapSwitch.RETURN, MainHandRules.gapSwitch(true, false, false, true, true, true, true, true, false));
        assertEquals(MainHandRules.GapSwitch.RETURN, MainHandRules.gapSwitch(true, true, false, true, false, false, false, true, false),
                "the apples ran out");
    }
}
