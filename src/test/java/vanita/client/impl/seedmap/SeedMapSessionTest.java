package vanita.client.impl.seedmap;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SeedMapSessionTest {

    @Test
    void rowsSayWhatAndHowFar() {
        List<SeedMapSession.Result> rows = SeedMapSession.rows(List.of(
                new Found(StructureType.VILLAGE, 3, 4, 0),
                new Found(StructureType.STRONGHOLD, 0, 10, 2),
                new Found(StructureType.END_GATEWAY, 6, 8, 5)), 0, 0);
        assertEquals(new SeedMapSession.Result("Village - 5 m", 3, 4), rows.get(0));
        assertEquals("Ring 2 - 10 m", rows.get(1).label());
        assertEquals("Gateway #5 - 10 m", rows.get(2).label());
    }

    @Test
    void commonStructuresSearchCloser() {
        assertEquals(2000, SeedMapSession.radius(StructureType.MINESHAFT));
        assertEquals(2000, SeedMapSession.radius(StructureType.BURIED_TREASURE));
        assertEquals(20000, SeedMapSession.radius(StructureType.VILLAGE));
    }

    @Test
    void closestSortsAndCuts() {
        Found far = new Found(StructureType.STRONGHOLD, 3000, 0, 1);
        Found near = new Found(StructureType.STRONGHOLD, 0, -1500, 1);
        Found mid = new Found(StructureType.STRONGHOLD, 2000, 0, 1);
        assertEquals(List.of(near, mid), SeedMapSession.closest(List.of(far, near, mid), 0, 0, 2));
    }

    @Test
    void fixedPointsPerDimension() {
        SeedWorld world = new SeedWorld(TestSeeds.data(), TestSeeds.SEED);
        List<Found> overworld = SeedMapSession.fixedOf(world.dim(Dim.OVERWORLD));
        assertEquals(129, overworld.size());
        assertEquals(1, overworld.stream().filter(f -> f.type() == StructureType.SPAWN).count());
        List<Found> end = SeedMapSession.fixedOf(world.dim(Dim.END));
        assertEquals(21, end.size());
        assertEquals(new Found(StructureType.EXIT_PORTAL, 0, 0, 0), end.get(20));
        assertEquals(List.of(), SeedMapSession.fixedOf(world.dim(Dim.NETHER)));
    }
}
