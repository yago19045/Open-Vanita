package vanita.client.impl.grim;

import net.minecraft.world.entity.player.Input;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class GrimMoveSyncTest {

    private static Input keys(boolean forward, boolean backward, boolean left, boolean right) {
        return new Input(forward, backward, left, right, false, false, false);
    }

    private static final Input FORWARD = keys(true, false, false, false);

    /** Where the keys move the player at {@code yaw}, as Entity.getInputVector turns them; unit length or zero. */
    private static double[] world(Input in, float yaw) {
        double s = (in.left() ? 1 : 0) - (in.right() ? 1 : 0);
        double f = (in.forward() ? 1 : 0) - (in.backward() ? 1 : 0);
        double len = Math.hypot(s, f);
        if (len == 0) return new double[]{0, 0};
        s /= len;
        f /= len;
        double sin = Math.sin(Math.toRadians(yaw));
        double cos = Math.cos(Math.toRadians(yaw));
        return new double[]{s * cos - f * sin, f * cos + s * sin};
    }

    @Test
    void theSameYawKeepsTheKeys() {
        assertEquals(FORWARD, GrimMoveSync.rotate(FORWARD, 30f, 30f));
    }

    @Test
    void noMovementKeysStayAsTheyAre() {
        Input jump = new Input(false, false, false, false, true, true, true);
        assertSame(jump, GrimMoveSync.rotate(jump, 90f, 0f));
    }

    @Test
    void forwardWithTheCameraNinetyDegreesRightOfTheLockIsRight() {
        assertEquals(keys(false, false, false, true), GrimMoveSync.rotate(FORWARD, 90f, 0f));
    }

    @Test
    void forwardWithTheCameraNinetyDegreesLeftOfTheLockIsLeft() {
        assertEquals(keys(false, false, true, false), GrimMoveSync.rotate(FORWARD, -90f, 0f));
    }

    @Test
    void forwardFacingAwayFromTheLockIsBackward() {
        assertEquals(keys(false, true, false, false), GrimMoveSync.rotate(FORWARD, 180f, 0f));
    }

    @Test
    void halfwayTurnsRoundToADiagonal() {
        assertEquals(keys(true, false, false, true), GrimMoveSync.rotate(FORWARD, 45f, 0f));
        // Forward and left at 45 degrees: the left part cancels out (cos 45 - sin 45 = 0).
        assertEquals(FORWARD, GrimMoveSync.rotate(keys(true, false, true, false), 45f, 0f));
    }

    @Test
    void jumpShiftAndSprintStay() {
        Input in = new Input(true, false, false, false, true, true, true);
        Input out = GrimMoveSync.rotate(in, 180f, 0f);
        assertEquals(new Input(false, true, false, false, true, true, true), out);
    }

    @Test
    void atEveryMultipleOf45TheTurnedKeysMoveWhereTheCameraWould() {
        boolean[] bits = {false, true};
        for (boolean f : bits) for (boolean b : bits) for (boolean l : bits) for (boolean r : bits) {
            Input in = keys(f, b, l, r);
            for (int camera = -360; camera <= 360; camera += 45) {
                for (int lock = -180; lock <= 180; lock += 45) {
                    Input out = GrimMoveSync.rotate(in, camera, lock);
                    double[] want = world(in, camera);
                    double[] got = world(out, lock);
                    String where = in + " camera " + camera + " lock " + lock;
                    assertEquals(want[0], got[0], 1e-9, where);
                    assertEquals(want[1], got[1], 1e-9, where);
                }
            }
        }
    }
}
