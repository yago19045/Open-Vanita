package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PhaseMathTest {

    private static final double EPS = 1e-6;

    @Test
    void sectorsGoCounterClockwiseFromEast() {
        // Angle measured from +X towards +Z, 45° per sector, centred on each side and corner.
        assertEquals(0, PhaseMath.sector(0.9, 0.5));
        assertEquals(1, PhaseMath.sector(0.9, 0.9));
        assertEquals(2, PhaseMath.sector(0.5, 0.9));
        assertEquals(3, PhaseMath.sector(0.1, 0.9));
        assertEquals(4, PhaseMath.sector(0.1, 0.5));
        assertEquals(5, PhaseMath.sector(0.1, 0.1));
        assertEquals(6, PhaseMath.sector(0.5, 0.1));
        assertEquals(7, PhaseMath.sector(0.9, 0.1));
    }

    @Test
    void sectorWorksOnNegativeCoordinates() {
        // x=-0.1 sits in block -1, east of its centre -0.5.
        assertEquals(0, PhaseMath.sector(-0.1, -0.5));
        assertEquals(4, PhaseMath.sector(-0.9, -0.5));
    }

    @Test
    void lookSectorFollowsTheYaw() {
        // Yaw -90 looks at +X, 0 at +Z, 90 at -X, 180 at -Z; the diagonals are the corners.
        assertEquals(0, PhaseMath.lookSector(-90f));
        assertEquals(1, PhaseMath.lookSector(-45f));
        assertEquals(2, PhaseMath.lookSector(0f));
        assertEquals(3, PhaseMath.lookSector(45f));
        assertEquals(4, PhaseMath.lookSector(90f));
        assertEquals(5, PhaseMath.lookSector(135f));
        assertEquals(6, PhaseMath.lookSector(-180f));
        assertEquals(7, PhaseMath.lookSector(-135f));
        // Unwrapped yaws and the sector borders at 22.5°.
        assertEquals(2, PhaseMath.lookSector(720f));
        assertEquals(2, PhaseMath.lookSector(-22f));
        assertEquals(1, PhaseMath.lookSector(-23f));
    }

    @Test
    void sectorYawLooksBackAtTheSector() {
        for (int s = 0; s < 8; s++) assertEquals(s, PhaseMath.lookSector(PhaseMath.sectorYaw(s)));
        assertEquals(-90f, PhaseMath.sectorYaw(0), 1e-4);
        assertEquals(0f, PhaseMath.sectorYaw(2), 1e-4);
    }

    @Test
    void edgeIsOnTheFloorOfTheSectorsSideOrCorner() {
        assertArrayEquals(new double[]{1, 64, 0.5}, PhaseMath.edge(0.9, 64.3, 0.5, 0), EPS);
        assertArrayEquals(new double[]{1, 64, 1}, PhaseMath.edge(0.9, 64.3, 0.9, 1), EPS);
        assertArrayEquals(new double[]{0, 64, 0}, PhaseMath.edge(0.1, 64.0, 0.1, 5), EPS);
        assertArrayEquals(new double[]{-0.5, 64, -1}, PhaseMath.edge(-0.5, 64.9, -0.9, 6), EPS);
    }

    @Test
    void offsetPointsAtTheSectorsNeighbour() {
        assertArrayEquals(new int[]{1, 0}, PhaseMath.offset(0));
        assertArrayEquals(new int[]{1, 1}, PhaseMath.offset(1));
        assertArrayEquals(new int[]{0, 1}, PhaseMath.offset(2));
        assertArrayEquals(new int[]{-1, 1}, PhaseMath.offset(3));
        assertArrayEquals(new int[]{-1, 0}, PhaseMath.offset(4));
        assertArrayEquals(new int[]{-1, -1}, PhaseMath.offset(5));
        assertArrayEquals(new int[]{0, -1}, PhaseMath.offset(6));
        assertArrayEquals(new int[]{1, -1}, PhaseMath.offset(7));
    }

    @Test
    void dynamicPicksTheClosestSectorWithAWall() {
        boolean[] walls = new boolean[8];
        assertEquals(-1, PhaseMath.dynamicSector(0.9, 0.5, walls));
        walls[4] = true;
        assertEquals(4, PhaseMath.dynamicSector(0.9, 0.5, walls));
        walls[0] = true;
        assertEquals(0, PhaseMath.dynamicSector(0.9, 0.5, walls));
        // Standing near the south-east corner, the corner beats the far sides.
        walls[1] = true;
        assertEquals(1, PhaseMath.dynamicSector(0.85, 0.85, walls));
    }

    @Test
    void inACornerWalledOnBothSidesTheCornerBeatsTheSides() {
        // The fight log's spot: flush in the south-west corner (local 0.3, 0.7), walls south (2) and west (4).
        boolean[] walls = new boolean[8];
        walls[2] = true;
        walls[4] = true;
        walls[3] = true;
        walls[1] = true;
        walls[5] = true;
        assertEquals(3, PhaseMath.dynamicSector(-15.7, -11.3, walls));
        // In the middle of the block the sides stay closer than the slack allows.
        assertEquals(2, PhaseMath.dynamicSector(0.5, 0.5, walls));
        // Only one side walled: the corner beside it is not closed, so the side stays.
        boolean[] one = new boolean[8];
        one[2] = true;
        one[1] = true;
        one[3] = true;
        assertEquals(2, PhaseMath.dynamicSector(0.3, 0.7, one));
    }

    @Test
    void faceLandingIsJustOffTheFaceAboveTheFloor() {
        double inset = PhaseMath.INSET;
        double height = 64 + PhaseMath.LAND_HEIGHT;
        // Block at (3, 64, 5); its west face (normal -X) is at x=3.
        assertArrayEquals(new double[]{3 - inset, height, 5.5}, PhaseMath.faceLanding(3, 64, 5, -1, 0), EPS);
        // South face (normal +Z) is at z=6.
        assertArrayEquals(new double[]{3.5, height, 6 + inset}, PhaseMath.faceLanding(3, 64, 5, 0, 1), EPS);
    }

    @Test
    void edgeLandingIsPulledBackInsideTheBlock() {
        double inset = PhaseMath.INSET;
        // East side: x=1 edge, back towards the centre.
        assertArrayEquals(new double[]{1 - inset, 64.5 + PhaseMath.LAND_HEIGHT, 0.5}, PhaseMath.edgeLanding(0.9, 64.5, 0.5, 0), EPS);
        // North-west corner (sector 5): both axes pulled back.
        assertArrayEquals(new double[]{inset, 64 + PhaseMath.LAND_HEIGHT, inset}, PhaseMath.edgeLanding(0.1, 64, 0.1, 5), EPS);
    }

    @Test
    void hachimiLandsOnTheFloorTowardsTheClosestCornerWithAWall() {
        // Wall on -X only: the two -X corners qualify; standing at the -X, +Z side picks that one.
        PhaseMath.Wall west = (dx, dz) -> dx == -1 && dz == 0;
        double[] corner = PhaseMath.hachimiCorner(35, 45, 35.3, 45.6, 0.3, west);
        org.junit.jupiter.api.Assertions.assertArrayEquals(new double[]{35.2, 45.8}, corner, 1e-9);
        org.junit.jupiter.api.Assertions.assertNull(PhaseMath.hachimiCorner(35, 45, 35.5, 45.5, 0.3, (dx, dz) -> false));
        // A diagonal neighbour alone is enough.
        double[] diagonal = PhaseMath.hachimiCorner(0, 0, 0.5, 0.5, 0.3, (dx, dz) -> dx == 1 && dz == 1);
        org.junit.jupiter.api.Assertions.assertArrayEquals(new double[]{0.8, 0.8}, diagonal, 1e-9);
    }
}
