package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClickBudgetTest {
    @Test
    void roomShrinksWithEverySendAndComesBackAfterTheWindow() {
        ClickBudget budget = new ClickBudget(4000);
        for (int i = 0; i < 8; i++) budget.record(i * 10L);
        assertTrue(budget.room(100, 2, 10));
        assertFalse(budget.room(100, 3, 10));
        budget.record(100);
        budget.record(100);
        assertFalse(budget.room(200, 1, 10));
        // The first eight leave the window 4000 ms after they went out.
        assertTrue(budget.room(4075, 7, 10));
        assertEquals(2, budget.count(4099));
        assertEquals(0, budget.count(4100), "a send leaves the window exactly 4000 ms later");
    }

    @Test
    void placementsStopAtTheCapButTotemsGoOnUnderTheServerLimit() {
        ClickBudget budget = new ClickBudget(4000);
        int placed = 0;
        for (long now = 0; now < 4000 && budget.room(now, 2, ClickBudget.CAP); now += 50) {
            budget.record(now);
            budget.record(now);
            placed++;
        }
        assertEquals(ClickBudget.CAP / 2, placed);
        int totems = 0;
        while (budget.room(3999, 1, ClickBudget.TOTEM_CAP)) {
            budget.record(3999);
            totems++;
        }
        assertEquals(ClickBudget.TOTEM_CAP - ClickBudget.CAP, totems);
        assertTrue(ClickBudget.TOTEM_CAP < 82, "under the server's limit of 82 per 4000 ms");
    }
}
