package vanita.client.impl.util.render.chams;

import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** The edges of a model cube in its pose. Pure: JOML only. */
public final class CubeEdges {
    public static final int MAX_SEGMENTS = 12;
    /** Two points of three floats. */
    public static final int FLOATS_PER_SEGMENT = 6;

    private CubeEdges() {}

    /**
     * Writes every edge of the cube once, as {@code (ax, ay, az, bx, by, bz)} segments from {@code offset}.
     * Bounds are in model pixels (1/16 block), like ModelPart.Cube; {@code pose} is the part's pose. A cube
     * flat on one axis gives the 4 edges of its rectangle, one flat on two or three axes gives none.
     *
     * @return the number of segments written: 12, 4 or 0
     */
    public static int edges(float minX, float minY, float minZ, float maxX, float maxY, float maxZ,
                            Matrix4fc pose, float[] out, int offset) {
        int needed = MAX_SEGMENTS * FLOATS_PER_SEGMENT;
        if (offset < 0 || out.length - offset < needed) {
            throw new IllegalArgumentException("Need " + needed + " floats from offset " + offset + ", array has " + out.length);
        }
        float[] min = {minX / 16f, minY / 16f, minZ / 16f};
        float[] max = {maxX / 16f, maxY / 16f, maxZ / 16f};
        int flat = 0;
        for (int axis = 0; axis < 3; axis++) {
            if (min[axis] == max[axis]) flat |= 1 << axis;
        }
        if (Integer.bitCount(flat) >= 2) return 0;

        // Corner bit 1 picks max x, bit 2 max y, bit 4 max z.
        Vector3f[] corners = new Vector3f[8];
        for (int corner = 0; corner < 8; corner++) {
            corners[corner] = pose.transformPosition(
                    (corner & 1) != 0 ? max[0] : min[0],
                    (corner & 2) != 0 ? max[1] : min[1],
                    (corner & 4) != 0 ? max[2] : min[2], new Vector3f());
        }
        int count = 0;
        for (int corner = 0; corner < 8; corner++) {
            // On a flat axis the max corners repeat the min ones.
            if ((corner & flat) != 0) continue;
            for (int axis = 0; axis < 3; axis++) {
                int bit = 1 << axis;
                if ((corner & bit) != 0 || (flat & bit) != 0) continue;
                Vector3f a = corners[corner];
                Vector3f b = corners[corner | bit];
                int i = offset + count * FLOATS_PER_SEGMENT;
                out[i] = a.x;
                out[i + 1] = a.y;
                out[i + 2] = a.z;
                out[i + 3] = b.x;
                out[i + 4] = b.y;
                out[i + 5] = b.z;
                count++;
            }
        }
        return count;
    }
}
