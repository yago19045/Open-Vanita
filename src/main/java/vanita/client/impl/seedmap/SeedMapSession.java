package vanita.client.impl.seedmap;

import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import vanita.client.EntryPoint;
import vanita.client.impl.util.log.Log;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The SeedMap's state across GUI openings: the seed in play, its generated world, the tile textures and the
 * searches. Called from the render thread; every answer is immediate (null: not yet) and the work goes to a pool of
 * three low-priority daemon threads. Nothing is asked for while the page is hidden, so nothing runs then.
 */
public final class SeedMapSession {

    public record Result(String label, int x, int z) {
    }

    /** A search's answer; {@code searching} while it runs. */
    public record Results(String title, Dim dim, List<Result> rows, boolean searching) {
    }

    /** One piece of queued work, tied to the world it was asked for. */
    private record Job(SeedWorld world, Dim dim, Object what) {
    }

    private static final int MAX_JOBS = 6;
    private static final int RADIUS = 20000;
    private static final int SHORT_RADIUS = 2000;
    private static final int BIOME_RADIUS = 6400;
    private static final int BIOME_STEP = 32;

    private static SeedMapSession instance;

    private final ExecutorService pool = Executors.newFixedThreadPool(3, run -> {
        Thread thread = new Thread(run, "Vanita SeedMap");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private final Set<Job> pending = ConcurrentHashMap.newKeySet();
    private final Set<Job> broken = ConcurrentHashMap.newKeySet();
    private final AtomicInteger searchId = new AtomicInteger();
    private final TileTextures textures = new TileTextures();
    private final Map<Dim, List<Found>> fixed = new EnumMap<>(Dim.class);
    /** Replaced, never cleared, when the world changes: a search still running keeps the old one to itself. */
    private volatile Map<Dim, StructureScan> scans = new ConcurrentHashMap<>();
    private SeedStore store;
    private volatile SeedData data;
    private volatile boolean loading;
    private volatile boolean failed;
    private volatile SeedWorld world;
    private volatile Results results;

    private SeedMapSession() {
    }

    public static synchronized SeedMapSession get() {
        if (instance == null) instance = new SeedMapSession();
        return instance;
    }

    public SeedStore store() {
        if (store == null) store = SeedStore.standard();
        return store;
    }

    public boolean singleplayer() {
        return MC.getSingleplayerServer() != null;
    }

    /** The seed of the world being played: the integrated server's, or the one typed for this server; null if unknown. */
    public Long seed() {
        IntegratedServer server = MC.getSingleplayerServer();
        if (server != null) return server.getWorldGenSettings().options().seed();
        ServerData current = MC.getCurrentServer();
        return current == null ? null : store().seed(current.ip);
    }

    /** Remembers {@code seed} for the server being played on (null forgets it); false when not on a server. */
    public boolean typeSeed(Long seed) {
        ServerData current = MC.getCurrentServer();
        if (current == null || singleplayer()) return false;
        store().seed(current.ip, seed);
        return true;
    }

    /** The current seed's world, or null (no seed, or the vanilla data still loading). */
    public SeedWorld world() {
        Long seed = seed();
        SeedWorld current = world;
        if (seed == null) {
            if (current != null) drop();
            return null;
        }
        if (current != null && current.seed() == seed) return current;
        if (current != null) drop();
        if (data == null) {
            loadData();
            return null;
        }
        world = new SeedWorld(data, seed);
        return world;
    }

    private void loadData() {
        if (loading || failed) return;
        loading = true;
        pool.execute(() -> {
            try {
                data = SeedData.load(MC.gameDirectory.toPath().resolve(EntryPoint.MOD_ID).resolve("seedmap"));
            } catch (Throwable e) {
                failed = true;
                Log.error("SeedMap: the world generator could not load", e);
                rethrowFatal(e);
            } finally {
                loading = false;
            }
        });
    }

    private void drop() {
        world = null;
        scans = new ConcurrentHashMap<>();
        fixed.clear();
        textures.clear();
        pending.clear();
        broken.clear();
        searchId.incrementAndGet();
        results = null;
    }

    /** Errors past saving (out of memory and the like) go on up once they are logged. */
    private static void rethrowFatal(Throwable e) {
        if (e instanceof VirtualMachineError fatal) throw fatal;
    }

    /** What the bottom bar says about the generator; "" when ready. */
    public String status() {
        if (failed) return "World generator failed (see log)";
        if (data == null) return "Loading world generator...";
        return "";
    }

    public int pendingJobs() {
        return pending.size();
    }

    /** Queues {@code job} unless it is queued already, failed before, or the queue is full. */
    private void request(Job key, Runnable job) {
        if (key.world() == null || broken.contains(key) || pending.size() >= MAX_JOBS || !pending.add(key)) return;
        pool.execute(() -> {
            try {
                if (world == key.world()) job.run();
            } catch (Throwable e) {
                broken.add(key);
                Log.error("SeedMap: a map job failed", e);
                rethrowFatal(e);
            } finally {
                pending.remove(key);
            }
        });
    }

    /** The dimension of the current seed, or null while it is built. */
    public DimWorld dim(Dim dim) {
        SeedWorld owner = world();
        if (owner == null) return null;
        DimWorld built = owner.built(dim);
        if (built == null) request(new Job(owner, dim, "dim"), () -> owner.dim(dim));
        return built;
    }

    /** True when building {@code dim} of the current seed failed (it is not tried again for this seed). */
    public boolean dimFailed(Dim dim) {
        SeedWorld owner = world;
        return owner != null && broken.contains(new Job(owner, dim, "dim"));
    }

    /** The tile's texture, or null while it is painted. */
    public Identifier tile(DimWorld dim, int level, int tx, int tz, TilePainter.Layers layers) {
        TileTextures.Key key = new TileTextures.Key(dim.dim(), level, tx, tz, layers);
        Identifier id = textures.get(key);
        if (id != null) return id;
        SeedWorld owner = world;
        request(new Job(owner, dim.dim(), key), () -> {
            int[] pixels = TilePainter.paint(dim, level, tx, tz, layers);
            MC.execute(() -> {
                if (world == owner && textures.get(key) == null) textures.put(key, pixels);
            });
        });
        return null;
    }

    /** A tile already uploaded, without asking for it (stand-ins while the right zoom paints). */
    public Identifier cachedTile(Dim dim, int level, int tx, int tz, TilePainter.Layers layers) {
        return textures.get(new TileTextures.Key(dim, level, tx, tz, layers));
    }

    public StructureScan scan(DimWorld dim) {
        return scans.computeIfAbsent(dim.dim(), d -> new StructureScan(dim));
    }

    /** The cell's structures, or null while it is scanned. */
    public List<Found> cell(StructureScan scan, StructureScan.Cell cell) {
        List<Found> done = scan.cached(cell);
        if (done == null) request(new Job(world, scan.world().dim(), cell), () -> scan.scan(cell));
        return done;
    }

    /** The points that are not scanned: strongholds and spawn, gateways and the exit portal. */
    public List<Found> fixed(DimWorld dim) {
        return fixed.computeIfAbsent(dim.dim(), d -> fixedOf(dim));
    }

    static List<Found> fixedOf(DimWorld dim) {
        List<Found> out = new ArrayList<>();
        switch (dim.dim()) {
            case OVERWORLD -> {
                out.addAll(dim.strongholds());
                BlockPos spawn = dim.spawn();
                if (spawn != null) out.add(new Found(StructureType.SPAWN, spawn.getX(), spawn.getZ(), 0));
            }
            case END -> {
                for (EndGateways.Gateway gateway : EndGateways.of(dim.seed())) out.add(new Found(StructureType.END_GATEWAY, gateway.x(), gateway.z(), gateway.order()));
                out.add(new Found(StructureType.EXIT_PORTAL, 0, 0, 0));
            }
            case NETHER -> {
            }
        }
        return List.copyOf(out);
    }

    // ---- searches ----

    public Results results() {
        return results;
    }

    public void clearResults() {
        searchId.incrementAndGet();
        results = null;
    }

    /** The 10 closest {@code type} to ({@code x}, {@code z}) in {@code dim}. */
    public void nearest(StructureType type, Dim dim, double x, double z) {
        SeedWorld owner = world();
        if (owner == null) return;
        Map<Dim, StructureScan> ownScans = scans;
        search("Nearest " + type.label, dim, cancelled -> {
            DimWorld d = owner.dim(dim);
            List<Found> found = switch (type) {
                case STRONGHOLD, SPAWN, END_GATEWAY, EXIT_PORTAL -> closest(fixedOf(d).stream().filter(f -> f.type() == type).toList(), x, z, 10);
                default -> ownScans.computeIfAbsent(dim, k -> new StructureScan(d)).nearest(type, x, z, 10, radius(type), cancelled);
            };
            return rows(found, x, z);
        });
    }

    /** The closest point of biome {@code path}, like {@code /locate biome}. */
    public void nearestBiome(String path, Dim dim, int x, int z) {
        SeedWorld owner = world();
        if (owner == null) return;
        String name = biomeName(path);
        search("Nearest " + name, dim, cancelled -> {
            int[] at = owner.dim(dim).nearestBiome(path, x, z, BIOME_RADIUS, BIOME_STEP, cancelled);
            if (at == null) return List.of();
            return List.of(new Result(name + " - " + distance(Math.hypot(at[0] - x, at[1] - z)), at[0], at[1]));
        });
    }

    /** All 128 strongholds, ring by ring. */
    public void strongholds(double x, double z) {
        SeedWorld owner = world();
        if (owner == null) return;
        search("Strongholds", Dim.OVERWORLD, cancelled -> rows(owner.dim(Dim.OVERWORLD).strongholds(), x, z));
    }

    /** Runs a search; a newer one (or a new seed) cancels it. */
    private void search(String title, Dim dim, Function<BooleanSupplier, List<Result>> work) {
        int id = searchId.incrementAndGet();
        results = new Results(title, dim, List.of(), true);
        pool.execute(() -> {
            BooleanSupplier cancelled = () -> searchId.get() != id;
            List<Result> rows = List.of();
            Throwable error = null;
            try {
                rows = work.apply(cancelled);
            } catch (Throwable e) {
                error = e;
                Log.error("SeedMap: a search failed", e);
            }
            // A failed search still ends, so the panel never stays on "searching".
            if (!cancelled.getAsBoolean()) results = new Results(error == null ? title : title + " (failed)", dim, rows, false);
            if (error != null) rethrowFatal(error);
        });
    }

    // ---- pure helpers ----

    /** The biome's name in the game's language. */
    public static String biomeName(String path) {
        return Component.translatable("biome.minecraft." + path).getString();
    }

    /** "Ring 2", "Gateway #5" or the type's name. */
    public static String label(Found found) {
        return switch (found.type()) {
            case STRONGHOLD -> "Ring " + found.extra();
            case END_GATEWAY -> "Gateway #" + found.extra();
            default -> found.type().label;
        };
    }

    public static String distance(double blocks) {
        return Math.round(blocks) + " m";
    }

    static int radius(StructureType type) {
        return type == StructureType.MINESHAFT || type == StructureType.BURIED_TREASURE ? SHORT_RADIUS : RADIUS;
    }

    static List<Found> closest(List<Found> found, double x, double z, int count) {
        return found.stream().sorted(Comparator.comparingDouble(f -> f.distance(x, z))).limit(count).toList();
    }

    static List<Result> rows(List<Found> found, double x, double z) {
        List<Result> rows = new ArrayList<>(found.size());
        for (Found f : found) rows.add(new Result(label(f) + " - " + distance(f.distance(x, z)), f.x(), f.z()));
        return List.copyOf(rows);
    }
}
