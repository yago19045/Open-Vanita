package vanita.client.impl.seedmap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeedWorldTest {

    @Test
    void templatesLoad() {
        assertNotNull(TestSeeds.data().templates);
    }

    @Test
    void everyBiomeHasAColour() {
        TestSeeds.data().registries.lookupOrThrow(Registries.BIOME).listElementIds()
                .forEach(key -> assertTrue(BiomeColors.has(key.identifier().getPath()), key.identifier().toString()));
    }

    @Test
    void builtIsNullUntilDimBuildsItOnce() throws Exception {
        SeedWorld world = new SeedWorld(TestSeeds.data(), TestSeeds.SEED);
        assertNull(world.built(Dim.END));
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> world.dim(Dim.END));
            var b = pool.submit(() -> world.dim(Dim.END));
            DimWorld end = a.get();
            assertSame(end, b.get());
            assertSame(end, world.built(Dim.END));
            assertSame(end, world.dim(Dim.END));
            assertNull(world.built(Dim.NETHER));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void strongholdRingsHaveVanillaSizes() {
        int[] sizes = new int[9];
        for (int i = 0; i < 128; i++) sizes[DimWorld.ring(i, 128, 3)]++;
        assertEquals(List.of(0, 3, 6, 10, 15, 21, 28, 36, 9), toList(sizes));
    }

    @Test
    void oneHundredTwentyEightStrongholds() {
        DimWorld overworld = new SeedWorld(TestSeeds.data(), TestSeeds.SEED).dim(Dim.OVERWORLD);
        List<Found> strongholds = overworld.strongholds();
        assertEquals(128, strongholds.size());
        assertEquals(1, strongholds.get(0).extra());
        assertEquals(8, strongholds.get(127).extra());
        for (Found s : strongholds) assertEquals(StructureType.STRONGHOLD, s.type());
        double first = strongholds.get(0).distance(0, 0);
        assertTrue(first > 1000 && first < 3200, "ring 1 at " + first);
    }

    @Test
    void spawnIsTheSameEveryTime() {
        BlockPos a = new DimWorld(TestSeeds.data(), TestSeeds.SEED, Dim.OVERWORLD).spawn();
        BlockPos b = new DimWorld(TestSeeds.data(), TestSeeds.SEED, Dim.OVERWORLD).spawn();
        assertNotNull(a);
        assertEquals(a, b);
        assertNull(new DimWorld(TestSeeds.data(), TestSeeds.SEED, Dim.NETHER).spawn());
    }

    @Test
    void eachDimensionHasItsOwnBiomes() {
        SeedWorld world = new SeedWorld(TestSeeds.data(), TestSeeds.SEED);
        assertTrue(world.dim(Dim.NETHER).biomePaths().contains(DimWorld.path(world.dim(Dim.NETHER).biome(0, 0))));
        assertEquals("the_end", DimWorld.path(world.dim(Dim.END).biome(0, 0)));
        assertFalse(world.dim(Dim.OVERWORLD).biomePaths().contains("nether_wastes"));
        assertTrue(world.dim(Dim.OVERWORLD).biomePaths().contains("plains"));
        assertFalse(world.dim(Dim.OVERWORLD).biomePaths().contains("deep_dark"), "cave biomes are not on a surface map");
    }

    @Test
    void eachDimensionHasItsOwnStructures() {
        SeedWorld world = new SeedWorld(TestSeeds.data(), TestSeeds.SEED);
        assertTrue(types(world.dim(Dim.OVERWORLD)).containsAll(EnumSet.of(StructureType.VILLAGE, StructureType.MINESHAFT, StructureType.ANCIENT_CITY)));
        assertTrue(types(world.dim(Dim.NETHER)).containsAll(EnumSet.of(StructureType.FORTRESS, StructureType.BASTION, StructureType.RUINED_PORTAL)));
        assertFalse(types(world.dim(Dim.NETHER)).contains(StructureType.VILLAGE));
        assertEquals(EnumSet.of(StructureType.END_CITY), types(world.dim(Dim.END)));
    }

    @Test
    void surfaceIsAboveTheFloorAndBelowTheSky() {
        DimWorld overworld = new SeedWorld(TestSeeds.data(), TestSeeds.SEED).dim(Dim.OVERWORLD);
        double y = overworld.surface(0, 0);
        assertTrue(y > -64 && y < 320, "surface " + y);
    }

    @Test
    void findsANearbyPlainsOrSaysNo() {
        DimWorld overworld = new SeedWorld(TestSeeds.data(), TestSeeds.SEED).dim(Dim.OVERWORLD);
        int[] at = overworld.nearestBiome("plains", 0, 0, 6400, 32, () -> false);
        assertNotNull(at);
        assertEquals("plains", DimWorld.path(overworld.biome(at[0], at[1])));
        assertNull(overworld.nearestBiome("plains", 0, 0, 6400, 32, () -> true));
    }

    private static EnumSet<StructureType> types(DimWorld world) {
        EnumSet<StructureType> all = EnumSet.noneOf(StructureType.class);
        for (DimWorld.SetInfo set : world.sets()) all.addAll(set.types());
        return all;
    }

    private static List<Integer> toList(int[] values) {
        List<Integer> out = new ArrayList<>();
        for (int v : values) out.add(v);
        return out;
    }
}
