package vanita.client.impl.util.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vanita.client.impl.util.world.StrictFaces.Mode;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StrictFacesTest {

    private static final BlockPos BLOCK = new BlockPos(0, 64, 0);

    @Test
    void offAllowsEveryFace() {
        Vec3 eye = new Vec3(0.5, 65.62, 0.5);
        for (Direction face : Direction.values()) assertTrue(StrictFaces.allowed(Mode.Off, eye, 64, 1, BLOCK, face));
    }

    @Test
    void sidewaysOnlyTheFaceTurnedToYou() {
        Vec3 eye = new Vec3(2.5, 65.62, 0.5);
        assertTrue(StrictFaces.allowed(Mode.NCP, eye, 64, 1, BLOCK, Direction.EAST));
        assertFalse(StrictFaces.allowed(Mode.NCP, eye, 64, 1, BLOCK, Direction.WEST));
        assertFalse(StrictFaces.allowed(Mode.Grim, eye, 64, 1, BLOCK, Direction.NORTH));
        assertFalse(StrictFaces.allowed(Mode.Grim, eye, 64, 1, BLOCK, Direction.SOUTH));
    }

    @Test
    void ncpLetsYouClickTheTopFromBesideTheBlock() {
        // Standing on the same floor as the block: the eye is over the block's bottom but under its top.
        Vec3 eye = new Vec3(1.5, 64.62, 0.5);
        assertTrue(StrictFaces.allowed(Mode.NCP, eye, 63, 1, BLOCK, Direction.UP));
        assertFalse(StrictFaces.allowed(Mode.NCP, eye, 63, 1, BLOCK, Direction.DOWN));
    }

    @Test
    void grimNeedsAnEyeHeightOverTheTop() {
        // Feet on the floor beside the block (y 64): standing eye 65.62 is over the top at 65.
        assertTrue(StrictFaces.allowed(Mode.Grim, new Vec3(1.5, 65.62, 0.5), 64, 1, BLOCK, Direction.UP));
        // Feet one lower (y 63): the highest eye, 64.62, is under the top.
        assertFalse(StrictFaces.allowed(Mode.Grim, new Vec3(1.5, 64.62, 0.5), 63, 1, BLOCK, Direction.UP));
    }

    @Test
    void grimAllowsTheBottomWhenAnEyeHeightIsUnderIt() {
        // Feet at 63.5: crawling eye 63.9 is under the block's bottom at 64, even with the standing eye over it.
        assertTrue(StrictFaces.allowed(Mode.Grim, new Vec3(1.5, 65.12, 0.5), 63.5, 1, BLOCK, Direction.DOWN));
        assertFalse(StrictFaces.allowed(Mode.Grim, new Vec3(1.5, 65.62, 0.5), 64, 1, BLOCK, Direction.DOWN));
    }

    @Test
    void aLookCannotHitTheBottomOfABlockFromAbove() {
        // The fight log's ghost block: the bottom of -16,121,-12 clicked from an eye at 121.62.
        BlockPos clicked = new BlockPos(-16, 121, -12);
        Vec3 eye = new Vec3(-15.7, 121.62, -11.3);
        assertFalse(StrictFaces.visible(eye, clicked, Direction.DOWN));
        assertTrue(StrictFaces.visible(eye, new BlockPos(-16, 119, -12), Direction.UP));
        // Sideways: only from out past the face's plane.
        assertTrue(StrictFaces.visible(new Vec3(2.5, 65, 0.5), BLOCK, Direction.EAST));
        assertFalse(StrictFaces.visible(new Vec3(0.9, 65, 0.5), BLOCK, Direction.EAST));
    }
}
