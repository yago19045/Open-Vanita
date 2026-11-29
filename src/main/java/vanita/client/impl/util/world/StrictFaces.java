package vanita.client.impl.util.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Which faces of a block an anticheat lets you click (Mio's StrictDirection). Sideways both agree: the eye must be
 * more than half a block out past the block's centre on that side. Up and down differ:
 * <ul>
 *     <li>NCP: the top while the eye is at or over the block's bottom, the bottom while it is at or under it.</li>
 *     <li>Grim: the top when any height you could be looking from (standing, sneaking, crawling) is over the block,
 *     the bottom when one is under it.</li>
 * </ul>
 */
public final class StrictFaces {

    public enum Mode { Off, NCP, Grim }

    /** The eye heights Grim may take you at: standing, sneaking, swimming or crawling. */
    private static final double[] EYE_HEIGHTS = {1.62, 1.27, 0.4};

    private StrictFaces() {}

    /**
     * Whether {@code face} of {@code clicked} may be clicked from {@code eye}, with your feet at {@code feetY} and
     * your Scale attribute {@code scale} (Grim only). Off allows every face.
     */
    public static boolean allowed(Mode mode, Vec3 eye, double feetY, double scale, BlockPos clicked, Direction face) {
        if (mode == Mode.Off) return true;
        Vec3 centre = Vec3.atCenterOf(clicked);
        return switch (face) {
            case EAST -> eye.x - centre.x > 0.5;
            case WEST -> centre.x - eye.x > 0.5;
            case SOUTH -> eye.z - centre.z > 0.5;
            case NORTH -> centre.z - eye.z > 0.5;
            case UP -> mode == Mode.Grim ? anyEye(feetY, scale, y -> y > clicked.getY() + 1) : eye.y >= clicked.getY();
            case DOWN -> mode == Mode.Grim ? anyEye(feetY, scale, y -> y < clicked.getY()) : eye.y <= clicked.getY();
        };
    }

    /**
     * A look from {@code eye} can hit {@code face} of {@code clicked}: the eye is out past the face's plane. Grim checks
     * the click against the look, so a face the eye cannot see is a click it cancels (a ghost block).
     */
    public static boolean visible(Vec3 eye, BlockPos clicked, Direction face) {
        Vec3 centre = Vec3.atCenterOf(clicked);
        double outside = (eye.x - centre.x) * face.getStepX() + (eye.y - centre.y) * face.getStepY() + (eye.z - centre.z) * face.getStepZ();
        return outside > 0.5;
    }

    private static boolean anyEye(double feetY, double scale, java.util.function.DoublePredicate test) {
        for (double height : EYE_HEIGHTS) {
            if (test.test(feetY + height * scale)) return true;
        }
        return false;
    }
}
