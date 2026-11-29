package vanita.client.impl.util.combat;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrystalAwaitsTest {
    private static final BlockPos BASE = new BlockPos(3, 64, -2);

    @Test
    void anAwaitedClickTakesTheRoomAroundIt() {
        CrystalAwaits awaits = new CrystalAwaits();
        awaits.clicked(BASE, 1000, 1300);
        assertTrue(awaits.roomTaken(BASE.east()));
        assertFalse(awaits.roomTaken(BASE.east(2)));
        assertFalse(awaits.refused(BASE, 1100));
    }

    @Test
    void aClickWhoseCrystalNeverShowedIsRefusedUntilHalfASecondAfterIt() {
        CrystalAwaits awaits = new CrystalAwaits();
        awaits.clicked(BASE, 1000, 1300);
        awaits.expire(1301);
        assertFalse(awaits.roomTaken(BASE));
        assertTrue(awaits.refused(BASE, 1301));
        assertTrue(awaits.refused(BASE, 1499));
        assertFalse(awaits.refused(BASE, 1500));
        assertFalse(awaits.refused(BASE.above(), 1301));
    }

    @Test
    void aCrystalThatShowedIsNeverRefused() {
        CrystalAwaits awaits = new CrystalAwaits();
        awaits.clicked(BASE, 1000, 1300);
        awaits.spawned(BASE);
        awaits.expire(1301);
        assertFalse(awaits.refused(BASE, 1301));
        assertFalse(awaits.roomTaken(BASE));
    }

    @Test
    void aWaitLongerThanTheRefusalLeavesNothingRefused() {
        CrystalAwaits awaits = new CrystalAwaits();
        awaits.clicked(BASE, 1000, 1600);
        awaits.expire(1601);
        assertFalse(awaits.refused(BASE, 1601));
    }

    @Test
    void aClickRightAfterAHitIsNeverRefusedWhenItMisses() {
        CrystalAwaits awaits = new CrystalAwaits();
        awaits.clicked(BASE, 1000, 1300, false);
        assertTrue(awaits.roomTaken(BASE));
        awaits.expire(1301);
        assertFalse(awaits.roomTaken(BASE));
        assertFalse(awaits.refused(BASE, 1301));
    }
}
