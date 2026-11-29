package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;
import vanita.client.impl.util.player.AimArbiter.Request;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class AimArbiterTest {

    @Test
    void theHighestPriorityWins() {
        Request aura = new Request("aura", AimArbiter.KILL_AURA, 10f, 20f);
        Request mine = new Request("mine", AimArbiter.SPEEDMINE, 30f, 40f);
        Request crystal = new Request("crystal", AimArbiter.AUTO_CRYSTAL, 50f, 60f);
        assertSame(crystal, AimArbiter.pick(List.of(aura, crystal, mine)));
        assertSame(mine, AimArbiter.pick(List.of(aura, mine)));
    }

    @Test
    void autoExpBeatsKillAuraAndLosesToSpeedmineAndAutoCrystal() {
        Request aura = new Request("aura", AimArbiter.KILL_AURA, 10f, 20f);
        Request exp = new Request("exp", AimArbiter.AUTO_EXP, 0f, 90f);
        Request mine = new Request("mine", AimArbiter.SPEEDMINE, 30f, 40f);
        Request crystal = new Request("crystal", AimArbiter.AUTO_CRYSTAL, 50f, 60f);
        assertSame(exp, AimArbiter.pick(List.of(aura, exp)));
        assertSame(exp, AimArbiter.pick(List.of(exp, aura)));
        assertSame(mine, AimArbiter.pick(List.of(exp, mine)));
        assertSame(crystal, AimArbiter.pick(List.of(exp, crystal)));
        assertSame(crystal, AimArbiter.pick(List.of(aura, exp, mine, crystal)));
    }

    @Test
    void theFirstRequestWinsATie() {
        Request first = new Request("first", AimArbiter.SPEEDMINE, 1f, 2f);
        Request second = new Request("second", AimArbiter.SPEEDMINE, 3f, 4f);
        assertSame(first, AimArbiter.pick(List.of(first, second)));
    }

    @Test
    void noRequestGivesNull() {
        assertNull(AimArbiter.pick(List.of()));
    }
}
