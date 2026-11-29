package vanita.client.impl.seedmap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.biome.TheEndBiomeSource;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSpawnFinder;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;

/**
 * One dimension of one seed, answering with the game's own worldgen: the surface biome, a cheap surface height, and
 * whether a structure starts in a chunk. Thread-safe (vanilla generates chunks on many threads with the same
 * objects); built off the render thread.
 */
public final class DimWorld {

    /** A structure set the map scans region by region, with the types it can give in this dimension. */
    public record SetInfo(Holder<StructureSet> set, RandomSpreadStructurePlacement placement, EnumSet<StructureType> types) {
    }

    private final SeedData data;
    private final long seed;
    private final Dim dim;
    private final RandomState random;
    /** Uncached, so one sampler serves every thread (as RandomState.sampler() did before 26.3). */
    private final Climate.Sampler sampler;
    private final BiomeSource biomes;
    private final BiomeResolver resolver;
    /** The preliminary surface level (the aquifers' surface estimate); null where the dimension has none. */
    private final DensityFunction surface;
    /** The Overworld/Nether source, for surface sampling; null in the End. */
    private final MultiNoiseBiomeSource multiNoise;
    private final NoiseBasedChunkGenerator generator;
    private final LevelHeightAccessor height;
    private final ChunkGeneratorStructureState structures;
    private final List<SetInfo> sets;
    private final BlockPos spawn;
    private volatile List<Found> strongholds;

    public DimWorld(SeedData data, long seed, Dim dim) {
        this.data = data;
        this.seed = seed;
        this.dim = dim;
        var noise = data.registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(switch (dim) {
            case OVERWORLD -> NoiseGeneratorSettings.OVERWORLD;
            case NETHER -> NoiseGeneratorSettings.NETHER;
            case END -> NoiseGeneratorSettings.END;
        });
        random = RandomState.create(data.registries.lookupOrThrow(Registries.NOISE), seed, noise.value());
        sampler = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
        surface = noise.value().aquifers().map(Aquifer.Config::surfaceLevel).orElse(null);
        var presets = data.registries.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST);
        multiNoise = switch (dim) {
            case OVERWORLD -> MultiNoiseBiomeSource.createFromPreset(presets.getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
            case NETHER -> MultiNoiseBiomeSource.createFromPreset(presets.getOrThrow(MultiNoiseBiomeSourceParameterLists.NETHER));
            case END -> null;
        };
        biomes = multiNoise != null ? multiNoise : TheEndBiomeSource.create(data.registries.lookupOrThrow(Registries.BIOME));
        resolver = biomes.createResolver(sampler);
        generator = new NoiseBasedChunkGenerator(biomes, noise);
        height = LevelHeightAccessor.create(dim.minY, dim.height);
        // As the server builds it: in 26.3 the placements are relative to the dimension origin (the spawn chunk).
        structures = generator.createState(data.registries.lookupOrThrow(Registries.STRUCTURE_SET), random, seed);
        structures.ensureStructuresGenerated();
        sets = findSets();
        // Both are asked for every frame: work them out now, off the render thread (the strongholds wait for the
        // ring search ensureStructuresGenerated started).
        spawn = dim == Dim.OVERWORLD ? NoiseSpawnFinder.findSpawnPosition(noise.value().spawnTarget(),
                random.samplersWithContext(SamplerContext.builder().enableCaches().build())) : null;
        if (dim == Dim.OVERWORLD) strongholds();
    }

    public Dim dim() {
        return dim;
    }

    public long seed() {
        return seed;
    }

    /** The biome the map shows at block ({@code x}, {@code z}): the surface in the Overworld (no cave biomes), y 64 elsewhere. */
    public Holder<Biome> biome(int x, int z) {
        if (dim == Dim.OVERWORLD) {
            Climate.TargetPoint at = sampler.sample(x >> 2, 0, z >> 2);
            return multiNoise.getNoiseBiome(new Climate.TargetPoint(at.temperature(), at.humidity(), at.continentalness(), at.erosion(), 0L, at.weirdness()));
        }
        return resolver.getNoiseBiome(x >> 2, 16, z >> 2);
    }

    /** A biome's id path ("plains"), or "" for an unregistered one. */
    public static String path(Holder<Biome> biome) {
        return biome.unwrapKey().map(key -> key.identifier().getPath()).orElse("");
    }

    /** Every biome this dimension's map can show, sorted; Overworld cave biomes left out. */
    public List<String> biomePaths() {
        TreeSet<String> paths = new TreeSet<>();
        for (Holder<Biome> biome : biomes.possibleBiomes()) paths.add(path(biome));
        if (dim == Dim.OVERWORLD) paths.removeAll(List.of("deep_dark", "dripstone_caves", "lush_caves"));
        return List.copyOf(paths);
    }

    /** The game's cheap surface estimate (preliminary surface level), for relief shading. */
    public double surface(int x, int z) {
        return surface == null ? 0 : random.sampleBlockValueUncached(surface, x, 0, z);
    }

    public List<SetInfo> sets() {
        return sets;
    }

    private List<SetInfo> findSets() {
        List<SetInfo> out = new ArrayList<>();
        for (Holder<StructureSet> set : structures.possibleStructureSets()) {
            if (!(set.value().placement() instanceof RandomSpreadStructurePlacement placement)) continue;
            EnumSet<StructureType> types = EnumSet.noneOf(StructureType.class);
            for (StructureSet.StructureSelectionEntry entry : set.value().structures()) {
                StructureType type = type(entry.structure());
                if (type != null && type.in(dim)) types.add(type);
            }
            if (!types.isEmpty()) out.add(new SetInfo(set, placement, types));
        }
        return List.copyOf(out);
    }

    private static StructureType type(Holder<Structure> structure) {
        return structure.unwrapKey().map(key -> StructureType.of(key.identifier().getPath())).orElse(null);
    }

    /**
     * The structure that starts in chunk ({@code cx}, {@code cz}) for this set, picked and validated exactly as
     * {@code ChunkGenerator.createStructures} does; null when none does. The result's type is null for a structure
     * the map leaves out.
     */
    public Found check(SetInfo info, int cx, int cz) {
        if (!info.placement().isStructureChunk(structures, cx, cz)) return null;
        ChunkPos chunk = new ChunkPos(cx, cz);
        List<StructureSet.StructureSelectionEntry> entries = new ArrayList<>(info.set().value().structures());
        if (entries.size() == 1) return generate(entries.get(0), chunk);
        WorldgenRandom pick = new WorldgenRandom(new LegacyRandomSource(0L));
        pick.setLargeFeatureSeed(seed, cx, cz);
        int total = 0;
        for (StructureSet.StructureSelectionEntry entry : entries) total += entry.weight();
        while (!entries.isEmpty()) {
            int j = pick.nextInt(total);
            int k = 0;
            for (StructureSet.StructureSelectionEntry entry : entries) {
                j -= entry.weight();
                if (j < 0) break;
                k++;
            }
            StructureSet.StructureSelectionEntry chosen = entries.get(k);
            Found found = generate(chosen, chunk);
            if (found != null) return found;
            entries.remove(k);
            total -= chosen.weight();
        }
        return null;
    }

    private Found generate(StructureSet.StructureSelectionEntry entry, ChunkPos chunk) {
        Structure structure = entry.structure().value();
        StructureType type = type(entry.structure());
        if (data.templates == null && structure instanceof JigsawStructure) {
            // No pieces to lay out: the chunk middle, if the biome there allows the structure.
            int x = chunk.getMiddleBlockX();
            int z = chunk.getMiddleBlockZ();
            return structure.biomes().contains(biome(x, z)) ? new Found(type, x, z, 0) : null;
        }
        Structure.GenerationContext context = new Structure.GenerationContext(data.registries, generator, biomes, sampler, random,
                data.templates, seed, chunk, height, structure.biomes()::contains);
        return structure.findValidGenerationPoint(context)
                .map(stub -> new Found(type, stub.position().getX(), stub.position().getZ(), 0))
                .orElse(null);
    }

    /** The Overworld's strongholds in vanilla order, {@code extra} = ring 1..8; empty elsewhere. */
    public List<Found> strongholds() {
        List<Found> done = strongholds;
        if (done != null) return done;
        List<Found> out = new ArrayList<>();
        for (Holder<StructureSet> set : structures.possibleStructureSets()) {
            if (!(set.value().placement() instanceof ConcentricRingsStructurePlacement rings)) continue;
            List<ChunkPos> chunks = structures.getRingPositionsFor(rings);
            if (chunks == null) continue;
            for (int i = 0; i < chunks.size(); i++) {
                ChunkPos c = chunks.get(i);
                out.add(new Found(StructureType.STRONGHOLD, c.getMiddleBlockX(), c.getMiddleBlockZ(), ring(i, rings.count(), rings.spread())));
            }
        }
        strongholds = List.copyOf(out);
        return strongholds;
    }

    /** The ring (1..) of the {@code index}th position, as {@code ChunkGeneratorStructureState.generateRingPositions} lays them. */
    static int ring(int index, int count, int spread) {
        int perRing = spread;
        int inRing = 0;
        int ring = 0;
        for (int n = 0; n < count; n++) {
            if (n == index) return ring + 1;
            if (++inRing == perRing) {
                ring++;
                inRing = 0;
                perRing += 2 * perRing / (ring + 1);
                perRing = Math.min(perRing, count - n);
            }
        }
        return ring + 1;
    }

    /** The point the game starts its spawn search from (the real spawn is the first good block near it); null outside the Overworld. */
    public BlockPos spawn() {
        return spawn;
    }

    /**
     * The closest point (on a {@code step} grid, square rings outward like {@code /locate biome}) within
     * {@code radius} blocks whose map biome is {@code path}; null when none, or when {@code cancelled} says stop.
     */
    public int[] nearestBiome(String path, int x, int z, int radius, int step, BooleanSupplier cancelled) {
        for (int r = 0; r <= radius; r += step) {
            if (cancelled.getAsBoolean()) return null;
            int[] best = null;
            double bestDistance = Double.MAX_VALUE;
            for (int dx = -r; dx <= r; dx += step) {
                boolean edge = Math.abs(dx) == r;
                for (int dz = -r; dz <= r; dz += edge ? step : 2 * r) {
                    int px = x + dx;
                    int pz = z + dz;
                    if (!path.equals(path(biome(px, pz)))) continue;
                    double d = (double) dx * dx + (double) dz * dz;
                    if (d < bestDistance) {
                        bestDistance = d;
                        best = new int[]{px, pz};
                    }
                    if (r == 0) break;
                }
                if (r == 0) break;
            }
            if (best != null) return best;
        }
        return null;
    }
}
