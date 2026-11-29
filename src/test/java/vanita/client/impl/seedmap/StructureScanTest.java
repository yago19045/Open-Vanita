package vanita.client.impl.seedmap;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructureScanTest {

    private static StructureScan overworld() {
        return new StructureScan(new SeedWorld(TestSeeds.data(), TestSeeds.SEED).dim(Dim.OVERWORLD));
    }

    private static DimWorld.SetInfo setOf(StructureScan scan, StructureType type) {
        for (DimWorld.SetInfo set : scan.world().sets()) if (set.types().contains(type)) return set;
        throw new AssertionError("no set for " + type);
    }

    @Test
    void cellsAreAtLeastThirtyTwoChunks() {
        StructureScan scan = overworld();
        DimWorld.SetInfo villages = setOf(scan, StructureType.VILLAGE);
        assertEquals(1, StructureScan.regionsPerCell(villages));
        assertEquals(34 * 16, StructureScan.cellBlocks(villages));
        DimWorld.SetInfo mineshafts = setOf(scan, StructureType.MINESHAFT);
        assertEquals(32, StructureScan.regionsPerCell(mineshafts));
        assertEquals(512, StructureScan.cellBlocks(mineshafts));
        assertEquals(4, StructureScan.cells(villages, -544, -544, 543, 543).size());
    }

    @Test
    void countMatchesTheCells() {
        StructureScan scan = overworld();
        for (StructureType type : List.of(StructureType.VILLAGE, StructureType.MINESHAFT)) {
            DimWorld.SetInfo set = setOf(scan, type);
            double[][] boxes = {{-544, -544, 543, 543}, {0, 0, 0, 0}, {-1000.5, 37, 2400.2, 9000}, {-20000, -15000, -19000, 300}};
            for (double[] b : boxes) assertEquals(StructureScan.cells(set, b[0], b[1], b[2], b[3]).size(), StructureScan.count(set, b[0], b[1], b[2], b[3]));
        }
    }

    @Test
    void findsTheVillageTheSpikeFound() {
        StructureScan scan = overworld();
        DimWorld.SetInfo villages = setOf(scan, StructureType.VILLAGE);
        List<Found> all = new ArrayList<>();
        for (StructureScan.Cell cell : StructureScan.cells(villages, -1000, -1000, 1000, 1000)) all.addAll(scan.scan(cell));
        assertTrue(all.contains(new Found(StructureType.VILLAGE, -276, 156, 0)), "villages: " + all);
    }

    @Test
    void scansAreCached() {
        StructureScan scan = overworld();
        StructureScan.Cell cell = new StructureScan.Cell(setOf(scan, StructureType.VILLAGE), 0, 0);
        assertNull(scan.cached(cell));
        List<Found> first = scan.scan(cell);
        assertSame(first, scan.cached(cell));
        assertSame(first, scan.scan(cell));
    }

    @Test
    void nearestIsSortedAndRepeatable() {
        StructureScan scan = overworld();
        List<Found> near = scan.nearest(StructureType.VILLAGE, 0, 0, 10, 20000, () -> false);
        assertEquals(10, near.size());
        for (int i = 1; i < near.size(); i++) assertTrue(near.get(i - 1).distance(0, 0) <= near.get(i).distance(0, 0));
        for (Found f : near) assertEquals(StructureType.VILLAGE, f.type());
        assertEquals(near, overworld().nearest(StructureType.VILLAGE, 0, 0, 10, 20000, () -> false));
    }

    @Test
    void nearestStopsWhenCancelled() {
        assertTrue(overworld().nearest(StructureType.VILLAGE, 0, 0, 10, 20000, () -> true).isEmpty());
    }

    @Test
    void netherFortressesExist() {
        StructureScan nether = new StructureScan(new SeedWorld(TestSeeds.data(), TestSeeds.SEED).dim(Dim.NETHER));
        List<Found> fortresses = nether.nearest(StructureType.FORTRESS, 0, 0, 3, 3000, () -> false);
        assertFalse(fortresses.isEmpty());
        assertNotNull(fortresses.get(0));
        for (Found f : fortresses) assertTrue(f.distance(0, 0) <= 3000);
    }
}
