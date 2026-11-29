package vanita.client.impl.util.world;

/**
 * Detects 1x1 and 1x2 holes: an air footprint with two blocks of headroom,
 * whose floor and every horizontal neighbour survive explosions.
 * World access goes through {@link Surface} so the logic stays testable.
 */
public final class HoleFinder {

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private HoleFinder() {}

    public enum Kind { AIR, BEDROCK, BLAST_PROOF, OTHER }

    public enum Safety { BEDROCK, MIXED, OBSIDIAN }

    /** Footprint spans [x, x + sizeX) x [z, z + sizeZ) at feet level y. */
    public record Hole(int x, int y, int z, int sizeX, int sizeZ, Safety safety) {}

    @FunctionalInterface
    public interface Surface {
        Kind at(int x, int y, int z);
    }

    /** Whether the breakable block at a covered hole's inside position may be there. */
    @FunctionalInterface
    public interface Filler {
        boolean allows(int x, int y, int z);
    }

    /**
     * @return the hole whose minimum corner is (x, y, z), or null.
     * A double hole is only reported from its minimum cell, so scanning
     * every position yields each hole once.
     */
    public static Hole find(Surface s, int x, int y, int z, boolean doubles) {
        return find(s, null, x, y, z, doubles);
    }

    /**
     * A covered hole: walls and floor as in {@link #find}, but its two inside rows hold at least one block that is
     * neither bedrock nor blast proof and that {@code filler} allows; the rest is air. One mined out is a real hole.
     * Holes already open are left to {@link #find}.
     */
    public static Hole findCovered(Surface s, Filler filler, int x, int y, int z, boolean doubles) {
        return find(s, filler, x, y, z, doubles);
    }

    private static Hole find(Surface s, Filler filler, int x, int y, int z, boolean doubles) {
        Hole single = check(s, filler, x, y, z, 1, 1);
        if (single != null || !doubles) return single;
        Hole alongX = check(s, filler, x, y, z, 2, 1);
        return alongX != null ? alongX : check(s, filler, x, y, z, 1, 2);
    }

    /** {@code filler} null: an open hole, all air inside. Otherwise a covered one. */
    private static Hole check(Surface s, Filler filler, int x, int y, int z, int sizeX, int sizeZ) {
        boolean bedrock = false, blastProof = false, covered = false;
        for (int dx = 0; dx < sizeX; dx++) {
            for (int dz = 0; dz < sizeZ; dz++) {
                int cx = x + dx, cz = z + dz;
                for (int cy = y; cy <= y + 1; cy++) {
                    Kind inside = s.at(cx, cy, cz);
                    if (inside == Kind.AIR) continue;
                    if (filler == null || inside != Kind.OTHER || !filler.allows(cx, cy, cz)) return null;
                    covered = true;
                }

                Kind floor = s.at(cx, y - 1, cz);
                if (!isWall(floor)) return null;
                bedrock |= floor == Kind.BEDROCK;
                blastProof |= floor == Kind.BLAST_PROOF;

                for (int[] side : SIDES) {
                    int nx = cx + side[0], nz = cz + side[1];
                    if (nx >= x && nx < x + sizeX && nz >= z && nz < z + sizeZ) continue;
                    Kind wall = s.at(nx, y, nz);
                    if (!isWall(wall)) return null;
                    bedrock |= wall == Kind.BEDROCK;
                    blastProof |= wall == Kind.BLAST_PROOF;
                }
            }
        }
        if (filler != null && !covered) return null;
        Safety safety = bedrock && blastProof ? Safety.MIXED : bedrock ? Safety.BEDROCK : Safety.OBSIDIAN;
        return new Hole(x, y, z, sizeX, sizeZ, safety);
    }

    /**
     * Every cell of the hole has bedrock or a blast-proof block right over the head (a self trap): nobody gets in
     * or out without mining it.
     */
    public static boolean roofed(Surface s, Hole hole) {
        for (int dx = 0; dx < hole.sizeX(); dx++) {
            for (int dz = 0; dz < hole.sizeZ(); dz++) {
                if (!isWall(s.at(hole.x() + dx, hole.y() + 2, hole.z() + dz))) return false;
            }
        }
        return true;
    }

    private static boolean isWall(Kind kind) {
        return kind == Kind.BEDROCK || kind == Kind.BLAST_PROOF;
    }
}
