package vanita.client.impl.util.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CrystalSpotsTest {
    private static final BlockPos BASE = new BlockPos(0, 64, 0);

    @Test
    void aBaseAboveTheEyeShowsItsBottomAndTheSideTurnedToTheEye() {
        // Standing beside the base, the eye just under it: the top cannot be seen.
        Vec3 eye = new Vec3(2.0, 63.6, 0.5);
        assertEquals(List.of(Direction.DOWN, Direction.EAST), CrystalSpots.facingSides(eye, BASE));
    }

    @Test
    void aBaseBelowTheEyeShowsItsTop() {
        Vec3 eye = new Vec3(-1.5, 66.6, 2.5);
        assertEquals(List.of(Direction.UP, Direction.SOUTH, Direction.WEST), CrystalSpots.facingSides(eye, BASE));
    }

    @Test
    void anEyeLevelWithTheBaseShowsOnlyTheSide() {
        Vec3 eye = new Vec3(0.5, 64.5, -1.0);
        assertEquals(List.of(Direction.NORTH), CrystalSpots.facingSides(eye, BASE));
    }
}
