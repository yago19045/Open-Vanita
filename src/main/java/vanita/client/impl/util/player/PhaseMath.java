package vanita.client.impl.util.player;

/** Where Phase aims the pearl. Pure: no Minecraft. */
public final class PhaseMath {
    /** How far off the wall a landing aims: the body's 0.3 half-width then overlaps the wall by the rest. */
    public static final double INSET = 0.15;
    /** How far above the floor a landing aims, so the tick after it hits the floor or the wall. */
    public static final double LAND_HEIGHT = 0.1;

    private static final int[][] OFFSETS = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};

    private PhaseMath() {}

    /**
     * Which of the 8 sectors of its block the position is in: 0 east (+X), then counter-clockwise towards +Z in 45°
     * steps, so even numbers are sides and odd numbers are corners.
     */
    public static int sector(double x, double z) {
        double dx = x - (Math.floor(x) + 0.5);
        double dz = z - (Math.floor(z) + 0.5);
        double angle = Math.toDegrees(Math.atan2(dz, dx));
        if (angle < 0.0) angle += 360.0;
        return (int) Math.floor((angle + 22.5) / 45.0) & 7;
    }

    /** The sector a look along {@code yaw} points at, numbered as in {@link #sector}. */
    public static int lookSector(float yaw) {
        double r = Math.toRadians(yaw);
        double angle = Math.toDegrees(Math.atan2(Math.cos(r), -Math.sin(r)));
        if (angle < 0.0) angle += 360.0;
        return (int) Math.floor((angle + 22.5) / 45.0) & 7;
    }

    /** The yaw that looks from the block's centre towards the sector's side or corner. */
    public static float sectorYaw(int sector) {
        double angle = Math.toRadians((sector & 7) * 45.0);
        return (float) Math.toDegrees(Math.atan2(-Math.cos(angle), Math.sin(angle)));
    }

    /** The point on the block's floor at the sector's side (middle of the edge) or corner. */
    public static double[] edge(double x, double y, double z, int sector) {
        double x0 = Math.floor(x);
        double z0 = Math.floor(z);
        double x1 = x0 + 1.0;
        double z1 = z0 + 1.0;
        double bx = x0 + 0.5;
        double bz = z0 + 0.5;
        double floor = Math.floor(y);
        return switch (sector & 7) {
            case 0 -> new double[]{x1, floor, bz};
            case 1 -> new double[]{x1, floor, z1};
            case 2 -> new double[]{bx, floor, z1};
            case 3 -> new double[]{x0, floor, z1};
            case 4 -> new double[]{x0, floor, bz};
            case 5 -> new double[]{x0, floor, z0};
            case 6 -> new double[]{bx, floor, z0};
            default -> new double[]{x1, floor, z0};
        };
    }

    /** {dx, dz} from the player's block to the block the sector faces (diagonal for corners). */
    public static int[] offset(int sector) {
        return OFFSETS[sector & 7].clone();
    }

    /**
     * Dynamic: of the sectors that have a wall ({@code walls[s]}), the one whose edge is closest to the position;
     * -1 when none has.
     */
    public static int dynamicSector(double x, double z, boolean[] walls) {
        double fx = x - Math.floor(x);
        double fz = z - Math.floor(z);
        int best = -1;
        double bestDist = Double.MAX_VALUE;
        for (int s = 0; s < 8; s++) {
            if (!walls[s]) continue;
            double d = edgeDistance(fx, fz, s);
            if (d < bestDist) {
                bestDist = d;
                best = s;
            }
        }
        // A side beside a corner walled on both sides: the corner gets the body into both walls, the side into one
        // (and its landing at the side's middle walks the body off the other wall).
        if (best >= 0 && (best & 1) == 0) {
            int corner = -1;
            double cornerDist = Double.MAX_VALUE;
            for (int c : new int[]{(best + 7) & 7, (best + 1) & 7}) {
                if (!walls[c] || !walls[(c + 7) & 7] || !walls[(c + 1) & 7]) continue;
                double d = edgeDistance(fx, fz, c);
                if (d <= bestDist + CORNER_SLACK && d < cornerDist) {
                    cornerDist = d;
                    corner = c;
                }
            }
            if (corner >= 0) best = corner;
        }
        return best;
    }

    /** Dynamic: a corner walled on both sides wins over its side when it is at most this much further. */
    public static final double CORNER_SLACK = 0.15;

    private static double edgeDistance(double fx, double fz, int sector) {
        double[] e = edge(fx, 0, fz, sector);
        return Math.hypot(e[0] - fx, e[2] - fz);
    }

    /**
     * Where to land for the sector of the block the position (x, feet y, z) is in: its side or corner, pulled
     * {@link #INSET} back towards the block's centre, just above the feet.
     */
    public static double[] edgeLanding(double x, double y, double z, int sector) {
        double[] e = edge(x, y, z, sector);
        int[] out = offset(sector);
        return new double[]{e[0] - out[0] * INSET, y + LAND_HEIGHT, e[2] - out[1] * INSET};
    }

    /** Where to land against the side face of block (bx, by, bz) whose outward normal is (nx, nz). */
    public static double[] faceLanding(int bx, int by, int bz, int nx, int nz) {
        return new double[]{bx + 0.5 + nx * (0.5 + INSET), by + LAND_HEIGHT, bz + 0.5 + nz * (0.5 + INSET)};
    }

    /** Whether the block {@code dx, dz} off the player's block counts as a wall for {@link #hachimiCorner}. */
    @FunctionalInterface
    public interface Wall {
        boolean at(int dx, int dz);
    }

    /**
     * Hachimi's landing: on the floor of your block, {@code factor} from its middle towards each corner whose side,
     * other side or diagonal neighbour is a wall; the corner closest to where you stand (the first found on a tie).
     * Landing there, the body's 0.3 half-width overlaps both sides by 0.5 - factor - 0.3 less than the rest. Null when
     * no corner has a wall.
     */
    public static double[] hachimiCorner(int blockX, int blockZ, double x, double z, double factor, Wall wall) {
        double cx = blockX + 0.5;
        double cz = blockZ + 0.5;
        double[] best = null;
        double bestDistance = Double.MAX_VALUE;
        int[] signs = {1, -1};
        for (int sx : signs) {
            for (int sz : signs) {
                if (!wall.at(sx, 0) && !wall.at(0, sz) && !wall.at(sx, sz)) continue;
                double tx = cx + sx * factor;
                double tz = cz + sz * factor;
                double distance = Math.hypot(tx - x, tz - z);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = new double[]{tx, tz};
                }
            }
        }
        return best;
    }
}
