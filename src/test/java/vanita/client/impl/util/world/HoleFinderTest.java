package vanita.client.impl.util.world;

import org.junit.jupiter.api.Test;
import vanita.client.impl.util.world.HoleFinder.Hole;
import vanita.client.impl.util.world.HoleFinder.Kind;
import vanita.client.impl.util.world.HoleFinder.Safety;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;

class HoleFinderTest {

    /** Everything is air unless placed; y < 0 is solid ground of the given kind. */
    private static final class World implements HoleFinder.Surface {
        private final Map<String, Kind> blocks = new HashMap<>();
        private final Kind ground;

        World(Kind ground) {
            this.ground = ground;
        }

        World put(int x, int y, int z, Kind kind) {
            blocks.put(x + "," + y + "," + z, kind);
            return this;
        }

        /** Walls around the footprint cells at y = 0. */
        World ring(Kind kind, int[][] cells) {
            for (int[] c : cells) {
                int[][] around = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                for (int[] d : around) {
                    int nx = c[0] + d[0], nz = c[1] + d[1];
                    boolean inside = false;
                    for (int[] o : cells) inside |= o[0] == nx && o[1] == nz;
                    if (!inside) put(nx, 0, nz, kind);
                }
            }
            return this;
        }

        @Override
        public Kind at(int x, int y, int z) {
            Kind k = blocks.get(x + "," + y + "," + z);
            if (k != null) return k;
            return y < 0 ? ground : Kind.AIR;
        }
    }

    @Test
    void bedrockSingleHole() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}});
        Hole hole = HoleFinder.find(w, 0, 0, 0, false);
        assertEquals(new Hole(0, 0, 0, 1, 1, Safety.BEDROCK), hole);
    }

    @Test
    void obsidianSingleHole() {
        World w = new World(Kind.BLAST_PROOF).ring(Kind.BLAST_PROOF, new int[][]{{0, 0}});
        assertEquals(Safety.OBSIDIAN, HoleFinder.find(w, 0, 0, 0, false).safety());
    }

    @Test
    void mixedWallsAreMixed() {
        World w = new World(Kind.BEDROCK).ring(Kind.BLAST_PROOF, new int[][]{{0, 0}});
        assertEquals(Safety.MIXED, HoleFinder.find(w, 0, 0, 0, false).safety());
    }

    @Test
    void weakWallRejectsHole() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}}).put(1, 0, 0, Kind.OTHER);
        assertNull(HoleFinder.find(w, 0, 0, 0, false));
    }

    @Test
    void weakFloorRejectsHole() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}}).put(0, -1, 0, Kind.OTHER);
        assertNull(HoleFinder.find(w, 0, 0, 0, false));
    }

    @Test
    void blockedHeadroomRejectsHole() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}}).put(0, 1, 0, Kind.OTHER);
        assertNull(HoleFinder.find(w, 0, 0, 0, false));
    }

    @Test
    void solidCellIsNotAHole() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}}).put(0, 0, 0, Kind.BEDROCK);
        assertNull(HoleFinder.find(w, 0, 0, 0, false));
    }

    @Test
    void doubleHoleAlongXOnlyWhenEnabled() {
        World w = new World(Kind.BLAST_PROOF).ring(Kind.BLAST_PROOF, new int[][]{{0, 0}, {1, 0}});
        assertNull(HoleFinder.find(w, 0, 0, 0, false));
        assertEquals(new Hole(0, 0, 0, 2, 1, Safety.OBSIDIAN), HoleFinder.find(w, 0, 0, 0, true));
    }

    @Test
    void doubleHoleAlongZ() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}, {0, 1}});
        assertEquals(new Hole(0, 0, 0, 1, 2, Safety.BEDROCK), HoleFinder.find(w, 0, 0, 0, true));
    }

    @Test
    void doubleHoleReportedOnlyFromItsFirstCell() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}, {1, 0}});
        assertNull(HoleFinder.find(w, 1, 0, 0, true));
    }

    private static final HoleFinder.Filler ANY = (x, y, z) -> true;

    @Test
    void coveredHoleWithStoneInside() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}})
                .put(0, 0, 0, Kind.OTHER).put(0, 1, 0, Kind.OTHER);
        assertNull(HoleFinder.find(w, 0, 0, 0, false));
        assertEquals(new Hole(0, 0, 0, 1, 1, Safety.BEDROCK), HoleFinder.findCovered(w, ANY, 0, 0, 0, false));
    }

    @Test
    void coveredHoleWithOnlyTheHeadBlocked() {
        World w = new World(Kind.BLAST_PROOF).ring(Kind.BLAST_PROOF, new int[][]{{0, 0}}).put(0, 1, 0, Kind.OTHER);
        assertEquals(Safety.OBSIDIAN, HoleFinder.findCovered(w, ANY, 0, 0, 0, false).safety());
    }

    @Test
    void openHoleIsNotCovered() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}});
        assertNull(HoleFinder.findCovered(w, ANY, 0, 0, 0, false));
    }

    @Test
    void blastProofInsideIsNotCovered() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}});
        assertNull(HoleFinder.findCovered(w.put(0, 0, 0, Kind.BLAST_PROOF), ANY, 0, 0, 0, false));
        assertNull(HoleFinder.findCovered(w.put(0, 0, 0, Kind.BEDROCK), ANY, 0, 0, 0, false));
    }

    @Test
    void fillerRejectsBlock() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}}).put(0, 0, 0, Kind.OTHER);
        assertNull(HoleFinder.findCovered(w, (x, y, z) -> y != 0, 0, 0, 0, false));
    }

    @Test
    void coveredHoleStillNeedsBlastProofWalls() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}})
                .put(0, 0, 0, Kind.OTHER).put(1, 0, 0, Kind.OTHER);
        assertNull(HoleFinder.findCovered(w, ANY, 0, 0, 0, false));
    }

    @Test
    void coveredDoubleHole() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}, {1, 0}}).put(1, 0, 0, Kind.OTHER);
        assertEquals(new Hole(0, 0, 0, 2, 1, Safety.BEDROCK), HoleFinder.findCovered(w, ANY, 0, 0, 0, true));
    }

    @Test
    void blastProofOverTheHeadRoofsTheHole() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}});
        Hole hole = HoleFinder.find(w, 0, 0, 0, false);
        assertFalse(HoleFinder.roofed(w, hole));
        assertFalse(HoleFinder.roofed(w.put(0, 2, 0, Kind.OTHER), hole));
        assertTrue(HoleFinder.roofed(w.put(0, 2, 0, Kind.BLAST_PROOF), hole));
        assertTrue(HoleFinder.roofed(w.put(0, 2, 0, Kind.BEDROCK), hole));
    }

    @Test
    void doubleHoleIsRoofedOnlyWhenBothCellsAre() {
        World w = new World(Kind.BEDROCK).ring(Kind.BEDROCK, new int[][]{{0, 0}, {1, 0}}).put(0, 2, 0, Kind.BEDROCK);
        Hole hole = HoleFinder.find(w, 0, 0, 0, true);
        assertFalse(HoleFinder.roofed(w, hole));
        assertTrue(HoleFinder.roofed(w.put(1, 2, 0, Kind.BLAST_PROOF), hole));
    }
}
