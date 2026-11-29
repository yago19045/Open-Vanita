package vanita.client.impl.modules.categories.player;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.util.world.StrictFaces;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Speedmine's pure maths: break progress, rebreak delay, reach, colours, rotation limit and destroy faces. */
final class SpeedmineMath {
    /** Heights of the body points the synced reach and Grim's faces are checked from, times the player's scale. */
    static final float[] BODY_HEIGHTS = {1.62f, 1.27f, 0.4f};
    /** The order faces are tried in; the first one left is the destroy face. */
    private static final Direction[] FACE_ORDER = {Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP};
    private static final long MIN_REBREAK_MS = 750L;

    private SpeedmineMath() {}

    /**
     * Progress per tick; Damage of it breaks the block.
     *
     * @param hardness   the block's destroy speed; -1 never breaks
     * @param toolSpeed  the item's speed on the block (1 for the hand)
     * @param efficiency Efficiency level, 0 for none; counts only when the tool is faster than the hand
     * @param haste      the dig speed amplifier (Haste or Conduit Power), -1 for none
     * @param fatigue    Mining Fatigue's amplifier, -1 for none
     * @param waterSlow  the eye is in water and the helmet has no Aqua Affinity
     * @param wrongTool  the block needs a tool to drop and this is not one
     */
    static double breakProgress(float hardness, double toolSpeed, int efficiency, int haste, int fatigue,
                                boolean waterSlow, boolean onGround, boolean wrongTool) {
        if (hardness == -1f) return 0.0;
        double speed = toolSpeed;
        if (speed > 1.0 && efficiency > 0) speed += efficiency * efficiency + 1;
        if (haste >= 0) speed *= 1.0f + (haste + 1) * 0.2f;
        if (fatigue >= 0) {
            speed *= switch (fatigue) {
                case 0 -> 0.3f;
                case 1 -> 0.09f;
                case 2 -> 0.0027f;
                default -> 0.00081f;
            };
        }
        if (waterSlow) speed /= 5.0;
        if (!onGround) speed /= 5.0;
        double perHardness = speed / hardness;
        return wrongTool ? perHardness / 100 : perHardness / 30;
    }

    /**
     * How long after the break the instant rebreak waits before it starts over: fifteen times the ping in whole ticks,
     * at least 750 ms, stretched by a slow server; InstantDelay is then added as milliseconds.
     */
    static long rebreakDelayMs(int latencyMs, float tickScale, float instantDelay) {
        double latencyTicks = (latencyMs * 15.0f) / 50f;
        long delay = (long) (Math.ceil(latencyTicks) * 50.0);
        delay = Math.max(delay, MIN_REBREAK_MS);
        delay = (long) ((float) delay / tickScale);
        return (long) ((float) delay + instantDelay);
    }

    static double distanceToBounds(Vec3 point, AABB box) {
        double x = Math.clamp(point.x, box.minX, box.maxX);
        double y = Math.clamp(point.y, box.minY, box.maxY);
        double z = Math.clamp(point.z, box.minZ, box.maxZ);
        return point.distanceTo(new Vec3(x, y, z));
    }

    /** The nearest of the body points above {@code feet} to {@code box}. */
    static double bodyDistance(Vec3 feet, double scale, AABB box) {
        double nearest = Double.MAX_VALUE;
        for (float height : BODY_HEIGHTS) {
            double distance = distanceToBounds(feet.add(0.0, height * scale, 0.0), box);
            if (distance < nearest) nearest = distance;
        }
        return nearest;
    }

    /** Progress colour: red until 80 %, then toward green. */
    static float[] progressRgb(float progress) {
        if (progress <= 0.8f) return new float[]{0.8f, 0f, 0f};
        float p = (0.2f - (1.0f - progress)) / 0.2f;
        return new float[]{Math.max(0.8f - p, 0f), p * 0.8f, 0f};
    }

    /**
     * Rotate: whether to look at the block this tick. Limit 1 (Off) always; otherwise once progress over Damage reaches
     * Limit, and with AutoSwap None and HoldingBest only while the best tool is held.
     */
    static boolean rotates(float limit, float progress, float damage, boolean noSwap, boolean holdingBest, boolean holdingTool) {
        if (limit == 1.0f) return true;
        if (!(progress / damage >= limit)) return false;
        return !(noSwap && holdingBest && !holdingTool);
    }

    /**
     * The faces that may be hit, in try order. NCP drops faces covered by an occupied solid block ({@code covered});
     * the top face goes above the world; sides facing away from the eye go; Grim drops the top (bottom) face when no
     * body point is above (below) the block, otherwise the eye height decides.
     */
    static List<Direction> strictFaces(BlockPos pos, Vec3 eye, Vec3 feet, double scale, StrictFaces.Mode mode,
                                       Predicate<Direction> covered, int topY) {
        List<Direction> faces = new ArrayList<>(List.of(FACE_ORDER));
        if (mode == StrictFaces.Mode.NCP) {
            for (Direction direction : FACE_ORDER) {
                if (covered.test(direction)) faces.remove(direction);
            }
        }
        if (pos.getY() + 1 > topY) faces.remove(Direction.UP);
        double dx = eye.x - (pos.getX() + 0.5);
        double dz = eye.z - (pos.getZ() + 0.5);
        if (dx > 0.5) {
            faces.remove(Direction.WEST);
        } else if (dx < -0.5) {
            faces.remove(Direction.EAST);
        } else {
            faces.remove(Direction.WEST);
            faces.remove(Direction.EAST);
        }
        if (dz > 0.5) {
            faces.remove(Direction.NORTH);
        } else if (dz < -0.5) {
            faces.remove(Direction.SOUTH);
        } else {
            faces.remove(Direction.NORTH);
            faces.remove(Direction.SOUTH);
        }
        if (mode == StrictFaces.Mode.Grim) {
            boolean noneAbove = true;
            boolean noneBelow = true;
            for (float height : BODY_HEIGHTS) {
                double y = feet.y + height * scale;
                if (y > pos.getY() + 1) noneAbove = false;
                if (y < pos.getY()) noneBelow = false;
            }
            if (noneAbove) faces.remove(Direction.UP);
            if (noneBelow) faces.remove(Direction.DOWN);
        } else {
            if (eye.y < pos.getY()) faces.remove(Direction.UP);
            if (eye.y > pos.getY()) faces.remove(Direction.DOWN);
        }
        return faces;
    }
}
