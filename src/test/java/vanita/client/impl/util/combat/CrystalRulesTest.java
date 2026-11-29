package vanita.client.impl.util.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrystalRulesTest {

    @Test
    void requiredDamageDropsForKillsAndFaceplace() {
        assertEquals(6f, CrystalRules.required(10f, 20f, 1f, false, 1.5f, 6f));
        assertEquals(0f, CrystalRules.required(20f, 20f, 1f, false, 1.5f, 6f));
        assertEquals(1.5f, CrystalRules.required(10f, 36f, 1f, true, 1.5f, 6f));
        assertEquals(6f, CrystalRules.required(40f, 20f, 0f, false, 1.5f, 6f));
    }

    @Test
    void lethalCountsCrystalsAndZeroIsOff() {
        assertTrue(CrystalRules.lethal(10f, 20f, 2f));
        assertFalse(CrystalRules.lethal(10f, 20f, 1.9f));
        assertFalse(CrystalRules.lethal(100f, 20f, 0f));
    }

    @Test
    void selfSafeHonoursMaxSelfAndAntiSuicide() {
        assertTrue(CrystalRules.selfSafe(8f, 8f, false, 5f));
        assertFalse(CrystalRules.selfSafe(8.5f, 8f, false, 36f));
        assertFalse(CrystalRules.selfSafe(8f, 8f, true, 10f));
        assertTrue(CrystalRules.selfSafe(7.9f, 8f, true, 10f));
    }

    @Test
    void faceplaceStartsAtTheHealthOrTheArmorThreshold() {
        assertTrue(CrystalRules.facePlacing(true, 36f, 4f, 10f, 10f, false, false));
        assertFalse(CrystalRules.facePlacing(true, 36f, 4f, 11f, 10f, false, false));
        assertTrue(CrystalRules.facePlacing(true, 4f, 4f, 100f, 10f, false, false));
        assertFalse(CrystalRules.facePlacing(true, 4.5f, 4f, 100f, 10f, false, false));
        assertFalse(CrystalRules.facePlacing(false, 0f, 4f, 0f, 10f, true, true));
    }

    @Test
    void shieldBreakerFaceplacesARaisedShield() {
        assertTrue(CrystalRules.facePlacing(true, 36f, 4f, 100f, 10f, true, true));
        assertFalse(CrystalRules.facePlacing(true, 36f, 4f, 100f, 10f, true, false));
        assertFalse(CrystalRules.facePlacing(true, 36f, 4f, 100f, 10f, false, true));
    }

    @Test
    void armorPercentIsInWholePercentsAndSkipsEmptySlots() {
        assertEquals(100f, CrystalRules.armorPercent(false, 0, 0));
        assertEquals(100f, CrystalRules.armorPercent(true, 407, 0));
        assertEquals(10f, CrystalRules.armorPercent(true, 100, 90));
        assertEquals(1f, CrystalRules.armorPercent(true, 100, 99));
    }

    @Test
    void damageSyncPacesOnlyCrystalsUnderMinDamageAndUnderFive() {
        assertEquals(2.0, CrystalRules.SYNC_SPEED, 1e-9);
        assertTrue(CrystalRules.synced(true, 2f, 8f));
        assertFalse(CrystalRules.synced(false, 2f, 8f));
        assertFalse(CrystalRules.synced(true, 8f, 8f));
        assertTrue(CrystalRules.synced(true, 5f, 8f));
        assertTrue(CrystalRules.synced(true, 3f, 4f));
        assertFalse(CrystalRules.synced(true, 4f, 4f));
    }

    private static boolean refused(float damage, float self, float required, boolean kills, boolean ownTotem) {
        return CrystalRules.refused(damage, self, 20f, required, 8f, true, 20f, kills, ownTotem, 1.1f);
    }

    @Test
    void aCrystalThatKillsYouIsRefusedUnlessItKillsWithYourTotemUp() {
        assertTrue(refused(10f, 20f, 6f, false, false));
        assertTrue(refused(25f, 20f, 6f, true, false));
        assertFalse(refused(25f, 20f, 6f, true, true));
        assertFalse(CrystalRules.refused(10f, 20f, 20f, 6f, 30f, false, 20f, false, false, 0f));
    }

    @Test
    void theRatioRefusesWhatHurtsYouNearlyAsMuch() {
        assertTrue(refused(7f, 7f, 6f, false, false));
        assertFalse(refused(7.7f, 7f, 6f, false, false));
        assertFalse(refused(25f, 19f, 6f, true, false));
        assertFalse(CrystalRules.refused(7f, 7f, 20f, 6f, 8f, true, 20f, false, false, 0f));
    }

    @Test
    void underRequiredOrOverMaxSelfIsRefusedUnlessItTakesTheWholeHealth() {
        assertTrue(refused(5f, 0f, 6f, false, false));
        assertFalse(refused(6f, 0f, 6f, false, false));
        assertTrue(refused(10f, 9f, 6f, false, false));
        assertFalse(CrystalRules.refused(20f, 9f, 20f, 6f, 8f, true, 20f, false, false, 1.1f));
    }

    @Test
    void aHeldSpotIsOnlyReplacedByBeatingItsRoundedDamage() {
        assertTrue(CrystalRules.beatsHeld(null, false, 1f));
        assertTrue(CrystalRules.beatsHeld(10f, true, 1f));
        assertFalse(CrystalRules.beatsHeld(10.4f, false, 10f));
        assertTrue(CrystalRules.beatsHeld(10.4f, false, 10.1f));
        assertFalse(CrystalRules.beatsHeld(10.6f, false, 11f));
        assertTrue(CrystalRules.beatsHeld(10.6f, false, 11.1f));
    }

    @Test
    void creditPacingActsAtTheRateOverTwentyTicks() {
        assertEquals(20, afterAFreshCredit(20.0));
        assertEquals(15, afterAFreshCredit(15.0));
        assertEquals(10, afterAFreshCredit(10.0));
        assertEquals(2, afterAFreshCredit(2.0));
        assertEquals(0, afterAFreshCredit(0.0));
        assertEquals(0, afterAFreshCredit(-5.0));
    }

    @Test
    void anEmptyCreditActsAtTheRateOverTwentyTicks() {
        for (int rate = 0; rate <= 20; rate++) {
            assertEquals(rate, actionsInTwentyTicks(0.0, rate), "rate " + rate);
        }
    }

    @Test
    void aDelayInMsIsAnActionRate() {
        assertEquals(20.0, CrystalRules.perSecond(0.0), 1e-9);
        assertEquals(20.0, CrystalRules.perSecond(50.0), 1e-9);
        assertEquals(10.0, CrystalRules.perSecond(100.0), 1e-9);
        assertEquals(1.0, CrystalRules.perSecond(1000.0), 1e-9);
        assertEquals(10, actionsInTwentyTicks(0.0, CrystalRules.perSecond(100.0)));
    }

    @Test
    void aDelayWaitsSinceTheLastAction() {
        assertTrue(CrystalRules.elapsed(1000L, 1000L, 0.0));
        assertFalse(CrystalRules.elapsed(1050L, 1000L, 100.0));
        assertTrue(CrystalRules.elapsed(1095L, 1000L, 100.0));
        assertTrue(CrystalRules.elapsed(1100L, 1000L, 100.0));
        assertFalse(CrystalRules.elapsed(1400L, 1000L, 500.0));
    }

    @Test
    void aFreshCreditActsAtOnce() {
        for (double rate : new double[]{-5.0, 0.0, 1.0, 2.0, 15.0, 20.0}) {
            assertTrue(CrystalRules.ready(CrystalRules.accrue(1.0, rate)), "rate " + rate);
        }
    }

    @Test
    void anIdleCreditCarriesOnlyOneActionOver() {
        for (double rate : new double[]{1.0, 2.0, 10.0, 15.0, 19.0}) {
            double credit = 0.0;
            for (int tick = 0; tick < 100; tick++) credit = CrystalRules.accrue(credit, rate);
            assertTrue(CrystalRules.ready(credit), "rate " + rate);
            assertFalse(CrystalRules.ready(credit - 1.0), "rate " + rate);
        }
    }

    /** The 20 ticks after a fresh credit (reset's 1.0) spent its first action. */
    private static int afterAFreshCredit(double perSecond) {
        return actionsInTwentyTicks(CrystalRules.accrue(1.0, perSecond) - 1.0, perSecond);
    }

    /** 20 ticks from {@code credit}: each tick accrues, and a ready credit spends 1 on one action. */
    private static int actionsInTwentyTicks(double credit, double perSecond) {
        int actions = 0;
        for (int tick = 0; tick < 20; tick++) {
            credit = CrystalRules.accrue(credit, perSecond);
            if (CrystalRules.ready(credit)) {
                credit -= 1.0;
                actions++;
            }
        }
        return actions;
    }

    @Test
    void swapWaitLastsItsTicksFromTheSlotChange() {
        assertTrue(CrystalRules.swapWaits(1099, 1000, 2));
        assertFalse(CrystalRules.swapWaits(1100, 1000, 2));
        assertTrue(CrystalRules.swapWaits(1024, 1000, 0.5));
    }

    @Test
    void noSwapWaitAtZeroTicks() {
        assertFalse(CrystalRules.swapWaits(1000, 1000, 0));
    }

    @Test
    void mineIgnoreCoversThePingPlusTwoTicks() {
        assertTrue(CrystalRules.mineIgnored(5, 120));
        assertFalse(CrystalRules.mineIgnored(6, 120));
        assertTrue(CrystalRules.mineIgnored(2, 0));
        assertFalse(CrystalRules.mineIgnored(3, 0));
        assertFalse(CrystalRules.mineIgnored(Integer.MAX_VALUE, 120));
    }

    @Test
    void aPendingCrystalTakesTheRoomOfEveryBaseAroundIt() {
        assertTrue(CrystalRules.roomTaken(0, 0, 0));
        assertTrue(CrystalRules.roomTaken(-1, -1, -1));
        assertTrue(CrystalRules.roomTaken(1, 0, -1));
        assertFalse(CrystalRules.roomTaken(2, 0, 0));
        assertFalse(CrystalRules.roomTaken(0, 2, 0));
        assertFalse(CrystalRules.roomTaken(1, 0, -2));
    }

    @Test
    void damageSyncSpeedsUpAsHealthAndArmorWear() {
        assertEquals(0f, CrystalRules.wear(36f, 100f), 1e-6);
        assertEquals(0f, CrystalRules.wear(20f, 100f), 1e-6);
        assertEquals(0.15f, CrystalRules.wear(19.5f, 100f), 1e-6);
        assertEquals(0.15f, CrystalRules.wear(15f, 100f), 1e-6);
        assertEquals(0.35f, CrystalRules.wear(14f, 100f), 1e-6);
        assertEquals(0.6f, CrystalRules.wear(9f, 100f), 1e-6);
        assertEquals(1f, CrystalRules.wear(4.5f, 100f), 1e-6);
        assertEquals(0.35f, CrystalRules.wear(36f, 50f), 1e-6);
        assertEquals(1f, CrystalRules.wear(36f, 20f), 1e-6);
        assertEquals(2.0, CrystalRules.syncSpeed(20.0, 0f), 1e-9);
        assertEquals(11.0, CrystalRules.syncSpeed(20.0, 0.5f), 1e-9);
        assertEquals(20.0, CrystalRules.syncSpeed(20.0, 1f), 1e-9);
        assertEquals(1.0, CrystalRules.syncSpeed(1.0, 0f), 1e-9);
    }
}
