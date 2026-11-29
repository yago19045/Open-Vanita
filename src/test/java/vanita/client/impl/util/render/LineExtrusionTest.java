package vanita.client.impl.util.render;

import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LineExtrusionTest {

    private static final float EPS = 1e-4f;

    @Test
    void joinedEdgesStopAtTheirSharedEndpoint() {
        Vector3f[] first = LineExtrusion.extrudeScreen(new Vector3f(0, 0, 0),
                new Vector3f(0.5f, 0, 0), new Matrix4f(), 800, 800, 1f, false);
        Vector3f[] second = LineExtrusion.extrudeScreen(new Vector3f(0.5f, 0, 0),
                new Vector3f(0.5f, 0.5f, 0), new Matrix4f(), 800, 800, 1f, false);
        assertEquals(0.5f, first[2].x, EPS);
        assertEquals(0.5f, first[3].x, EPS);
        assertEquals(0f, second[0].y, EPS);
        assertEquals(0f, second[1].y, EPS);
    }

    @Test
    void screenLineIncludesOnePixelForCoverageAtBothDepths() {
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70), 2f, 0.05f, 100f);
        Vector3f[] quad = LineExtrusion.extrudeScreen(new Vector3f(-1, 0, -2),
                new Vector3f(2, 0, -10), projection, 1600, 800, 1f, false);
        assertEquals(4, quad.length);
        assertEquals(2f, Math.abs(quad[0].y - quad[1].y) * 400f, EPS);
        assertEquals(2f, Math.abs(quad[2].y - quad[3].y) * 400f, EPS);
    }

    @Test
    void diagonalWidthUsesPhysicalPixelsWithNonSquareViewport() {
        Vector3f[] quad = LineExtrusion.extrudeScreen(new Vector3f(-0.5f, -0.5f, 0),
                new Vector3f(0.5f, 0.5f, 0), new Matrix4f(), 1600, 800, 3f, false);
        float dx = (quad[0].x - quad[1].x) * 800f;
        float dy = (quad[0].y - quad[1].y) * 400f;
        assertEquals(4f, Math.sqrt(dx * dx + dy * dy), EPS);
    }

    @Test
    void cameraCrossingIsClippedBeforePerspectiveDivide() {
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70), 2f, 0.05f, 100f);
        Vector3f[] quad = LineExtrusion.extrudeScreen(new Vector3f(0, 0, 1),
                new Vector3f(0.1f, 0.2f, -2), projection, 1600, 800, 1f, false);
        assertEquals(4, quad.length);
        for (Vector3f point : quad) {
            assertTrue(point.isFinite());
            assertTrue(point.z >= -1.0001f && point.z <= 1.0001f);
        }
        assertEquals(0, LineExtrusion.extrudeScreen(new Vector3f(0, 0, 1),
                new Vector3f(1, 0, 2), projection, 1600, 800, 1f, false).length);
    }

    @Test
    void zeroLengthAndSubpixelLinesStayFiniteAndVisible() {
        Vector3f[] quad = LineExtrusion.extrudeScreen(new Vector3f(), new Vector3f(),
                new Matrix4f(), 800, 800, 0.1f, false);
        assertEquals(4, quad.length);
        assertEquals(2f, Math.abs(quad[0].y - quad[1].y) * 400f, EPS);
        for (Vector3f point : quad) assertTrue(point.isFinite());
    }

    @Test
    void reversedZeroToOneDepthClipsAtBothCameraPlanes() {
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70), 2f, 100f, 0.05f, true);
        Vector3f[] quad = LineExtrusion.extrudeScreen(new Vector3f(-1, 0, -150),
                new Vector3f(0, 0, -2), projection, 1600, 800, 1f, true);
        assertEquals(4, quad.length);
        assertEquals(0f, quad[0].z, 1e-7f, "Far endpoint must be clipped before expansion");
        assertEquals(0, LineExtrusion.extrudeScreen(new Vector3f(-1, 0, -150),
                new Vector3f(1, 0, -200), projection, 1600, 800, 1f, true).length);
        Vector3f[] crossing = LineExtrusion.extrudeScreen(new Vector3f(0, 0, 1),
                new Vector3f(0.1f, 0.2f, -2), projection, 1600, 800, 1f, true);
        assertEquals(4, crossing.length);
        assertEquals(1f, crossing[0].z, EPS);
        for (Vector3f point : crossing) assertTrue(point.isFinite());
    }

    @Test
    void horizontalSegmentIsExtrudedPerpendicularlyOnY() {
        Vector2f[] v = LineExtrusion.extrude2D(0f, 0f, 10f, 0f, 4f);
        // perpendicular is (0, -1) by (dy, -dx)/len; so p1-left = (0, -0.5*4*-1) = (0, 2), p1-right = (0, -2).
        // But because perpendicular sign is (dy, -dx)/len = (0, -1), p1-left = p1 - perp*half = (0, 0) - (0,-2) = (0, 2).
        assertEquals(0f, v[0].x, EPS);
        assertEquals(2f, v[0].y, EPS);
        assertEquals(0f, v[1].x, EPS);
        assertEquals(-2f, v[1].y, EPS);
        assertEquals(10f, v[2].x, EPS);
        assertEquals(-2f, v[2].y, EPS);
        assertEquals(10f, v[3].x, EPS);
        assertEquals(2f, v[3].y, EPS);
    }

    @Test
    void verticalSegmentIsExtrudedPerpendicularlyOnX() {
        Vector2f[] v = LineExtrusion.extrude2D(0f, 0f, 0f, 10f, 4f);
        // dx=0, dy=10, len=10, perp = (dy, -dx)/len = (1, 0). p1-left = (0,0) - (2,0) = (-2, 0).
        assertEquals(-2f, v[0].x, EPS);
        assertEquals(0f,  v[0].y, EPS);
        assertEquals(2f,  v[1].x, EPS);
        assertEquals(0f,  v[1].y, EPS);
        assertEquals(2f,  v[2].x, EPS);
        assertEquals(10f, v[2].y, EPS);
        assertEquals(-2f, v[3].x, EPS);
        assertEquals(10f, v[3].y, EPS);
    }

    @Test
    void diagonalSegmentGetsNormalizedPerpendicular() {
        Vector2f[] v = LineExtrusion.extrude2D(0f, 0f, 10f, 10f, (float) Math.sqrt(8.0));
        // perpendicular normalized -> (10, -10)/√200 = (1/√2, -1/√2). half = √8/2 = √2.
        // p1-left = -perp*half = (-1, 1); p1-right = (1, -1).
        assertEquals(-1f, v[0].x, EPS);
        assertEquals( 1f, v[0].y, EPS);
        assertEquals( 1f, v[1].x, EPS);
        assertEquals(-1f, v[1].y, EPS);
        assertEquals(11f, v[2].x, EPS);
        assertEquals( 9f, v[2].y, EPS);
        assertEquals( 9f, v[3].x, EPS);
        assertEquals(11f, v[3].y, EPS);
    }

    @Test
    void degenerateZeroLengthReturnsQuadAtOrigin() {
        Vector2f[] v = LineExtrusion.extrude2D(5f, 7f, 5f, 7f, 4f);
        for (Vector2f p : v) {
            assertEquals(5f, p.x, EPS);
            assertEquals(7f, p.y, EPS);
        }
    }

    @Test
    void extrude3DForXAxisLineWithZViewIsPerpendicularOnY() {
        Vector3f[] v = LineExtrusion.extrude3D(
                new Vector3f(0, 0, 0), new Vector3f(10, 0, 0),
                new Vector3f(0, 0, -1),
                2f, 2f);
        // dir = (1,0,0). perp = dir x viewDir = (1,0,0) x (0,0,-1) = (0, 1, 0). half = 1.
        assertEquals(-1f, v[0].y, EPS); // p1 - perp*half
        assertEquals( 1f, v[1].y, EPS); // p1 + perp*half
        assertEquals( 1f, v[2].y, EPS); // p2 + perp*half
        assertEquals(-1f, v[3].y, EPS); // p2 - perp*half
    }
}
