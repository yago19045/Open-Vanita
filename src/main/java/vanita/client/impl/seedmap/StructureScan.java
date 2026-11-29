package vanita.client.impl.seedmap;

import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * The structures of one dimension, found cell by cell: a cell is a square of whole placement regions, at least 32
 * chunks a side. Every candidate chunk goes through {@link DimWorld#check}. Scans are cached for the seed's life.
 */
public final class StructureScan {

    /** A cell of {@code set}, in cell coordinates. */
    public record Cell(DimWorld.SetInfo set, int x, int z) {
    }

    private final DimWorld world;
    private final Map<Cell, List<Found>> cache = new ConcurrentHashMap<>();

    public StructureScan(DimWorld world) {
        this.world = world;
    }

    public DimWorld world() {
        return world;
    }

    public static int regionsPerCell(DimWorld.SetInfo set) {
        return Math.max(1, 32 / set.placement().spacing());
    }

    public static int cellBlocks(DimWorld.SetInfo set) {
        return regionsPerCell(set) * set.placement().spacing() * 16;
    }

    /** The cells of {@code set} touching the block rectangle ({@code x0}, {@code z0})-({@code x1}, {@code z1}). */
    public static List<Cell> cells(DimWorld.SetInfo set, double x0, double z0, double x1, double z1) {
        int size = cellBlocks(set);
        int cx0 = Math.floorDiv((int) Math.floor(x0), size);
        int cz0 = Math.floorDiv((int) Math.floor(z0), size);
        int cx1 = Math.floorDiv((int) Math.floor(x1), size);
        int cz1 = Math.floorDiv((int) Math.floor(z1), size);
        List<Cell> out = new ArrayList<>();
        for (int cz = cz0; cz <= cz1; cz++)
            for (int cx = cx0; cx <= cx1; cx++) out.add(new Cell(set, cx, cz));
        return out;
    }

    /** How many cells {@link #cells} would return, without building them. */
    public static long count(DimWorld.SetInfo set, double x0, double z0, double x1, double z1) {
        int size = cellBlocks(set);
        long w = Math.floorDiv((long) Math.floor(x1), size) - Math.floorDiv((long) Math.floor(x0), size) + 1;
        long h = Math.floorDiv((long) Math.floor(z1), size) - Math.floorDiv((long) Math.floor(z0), size) + 1;
        return Math.max(0, w) * Math.max(0, h);
    }

    /** The cell's structures if it was scanned, else null. */
    public List<Found> cached(Cell cell) {
        return cache.get(cell);
    }

    /** Scans the cell (or returns the earlier scan). Off the render thread. */
    public List<Found> scan(Cell cell) {
        List<Found> done = cache.get(cell);
        if (done != null) return done;
        DimWorld.SetInfo set = cell.set();
        int n = regionsPerCell(set);
        int spacing = set.placement().spacing();
        List<Found> out = new ArrayList<>();
        for (int rz = cell.z() * n; rz < (cell.z() + 1) * n; rz++) {
            for (int rx = cell.x() * n; rx < (cell.x() + 1) * n; rx++) {
                ChunkPos chunk = set.placement().getPotentialStructureChunk(world.seed(), rx * spacing, rz * spacing);
                Found found = world.check(set, chunk.x(), chunk.z());
                if (found != null && found.type() != null && set.types().contains(found.type())) out.add(found);
            }
        }
        List<Found> result = List.copyOf(out);
        List<Found> raced = cache.putIfAbsent(cell, result);
        return raced != null ? raced : result;
    }

    /**
     * Up to {@code count} structures of {@code type} closest to ({@code x}, {@code z}) within {@code radius} blocks,
     * closest first. Scans square rings of cells outward and stops once a ring cannot hold anything closer.
     */
    public List<Found> nearest(StructureType type, double x, double z, int count, int radius, BooleanSupplier cancelled) {
        List<Found> found = new ArrayList<>();
        for (DimWorld.SetInfo set : world.sets()) {
            if (!set.types().contains(type)) continue;
            int size = cellBlocks(set);
            int ox = Math.floorDiv((int) Math.floor(x), size);
            int oz = Math.floorDiv((int) Math.floor(z), size);
            for (int r = 0; (long) (r - 1) * size <= radius; r++) {
                for (int dz = -r; dz <= r; dz++) {
                    for (int dx = -r; dx <= r; dx++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        if (cancelled.getAsBoolean()) return List.of();
                        for (Found f : scan(new Cell(set, ox + dx, oz + dz))) if (f.type() == type) found.add(f);
                    }
                }
                // Anything in ring r+1 is at least r cells away.
                final int reach = r * size;
                if (found.stream().filter(f -> f.distance(x, z) <= reach).count() >= count) break;
            }
        }
        return found.stream()
                .filter(f -> f.distance(x, z) <= radius)
                .sorted(Comparator.comparingDouble(f -> f.distance(x, z)))
                .limit(count)
                .toList();
    }
}
