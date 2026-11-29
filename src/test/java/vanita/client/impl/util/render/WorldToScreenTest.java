package vanita.client.impl.util.render;

import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldToScreenTest {

    private static Matrix4f identity() { return new Matrix4f(); }

    private static Matrix4f perspective() {
        return new Matrix4f().perspective((float) Math.toRadians(70.0), 800f / 600f, 0.05f, 1000f);
    }

    private static Matrix4f viewLookingDownNegZ() {
        return new Matrix4f().lookAt(0, 0, 0,  0, 0, -1,  0, 1, 0);
    }

    @Test
    void projectsOriginToScreenCenterWithIdentityMatrices() {
        Optional<Vector2f> r = WorldToScreen.project(
                new Vector3f(0, 0, 0), new Vector3f(0, 0, 0),
                identity(), identity(), 800, 600);
        assertTrue(r.isPresent());
        assertEquals(400f, r.get().x, 1e-3);
        assertEquals(300f, r.get().y, 1e-3);
    }

    @Test
    void returnsEmptyWhenPointIsBehindCamera() {
        Optional<Vector2f> r = WorldToScreen.project(
                new Vector3f(0, 0, 5), new Vector3f(0, 0, 0),
                viewLookingDownNegZ(), perspective(), 800, 600);
        assertFalse(r.isPresent());
    }

    @Test
    void projectsPointToRightOfCameraOnRightHalfOfScreen() {
        Optional<Vector2f> r = WorldToScreen.project(
                new Vector3f(5, 0, -10), new Vector3f(0, 0, 0),
                viewLookingDownNegZ(), perspective(), 800, 600);
        assertTrue(r.isPresent());
        assertTrue(r.get().x > 400f, "expected x > 400, got " + r.get().x);
    }

    @Test
    void projectsPointAboveCameraOnTopHalfOfScreen() {
        Optional<Vector2f> r = WorldToScreen.project(
                new Vector3f(0, 5, -10), new Vector3f(0, 0, 0),
                viewLookingDownNegZ(), perspective(), 800, 600);
        assertTrue(r.isPresent());
        assertTrue(r.get().y < 300f, "expected y < 300, got " + r.get().y);
    }

    @Test
    void cameraTranslationIsSubtractedFromWorldPos() {
        // With camera at (10,0,0), a world point at (10,0,-10) should project to center.
        Optional<Vector2f> r = WorldToScreen.project(
                new Vector3f(10, 0, -10), new Vector3f(10, 0, 0),
                viewLookingDownNegZ(), perspective(), 800, 600);
        assertTrue(r.isPresent());
        assertEquals(400f, r.get().x, 1e-2);
        assertEquals(300f, r.get().y, 1e-2);
    }

    @Test
    void pointExactlyAtNearPlaneDoesNotThrow() {
        Optional<Vector2f> r = WorldToScreen.project(
                new Vector3f(0, 0, -0.05f), new Vector3f(0, 0, 0),
                viewLookingDownNegZ(), perspective(), 800, 600);
        assertTrue(r.isPresent());
        assertTrue(Float.isFinite(r.get().x));
        assertTrue(Float.isFinite(r.get().y));
    }

    @Test
    void veryFarPointProjectsWithFiniteCoordinates() {
        Optional<Vector2f> r = WorldToScreen.project(
                new Vector3f(0, 0, -999f), new Vector3f(0, 0, 0),
                viewLookingDownNegZ(), perspective(), 800, 600);
        assertTrue(r.isPresent());
        assertTrue(Float.isFinite(r.get().x));
        assertTrue(Float.isFinite(r.get().y));
    }
}
