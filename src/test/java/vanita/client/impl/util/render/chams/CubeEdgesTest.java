package vanita.client.impl.util.render.chams;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CubeEdgesTest {
    private static final Matrix4f IDENTITY = new Matrix4f();

    private static float[] buffer() {
        return new float[CubeEdges.MAX_SEGMENTS * CubeEdges.FLOATS_PER_SEGMENT];
    }

    @Test
    void fullCubeHasTwelveEdges() {
        assertEquals(12, CubeEdges.edges(0, 0, 0, 16, 16, 16, IDENTITY, buffer(), 0));
    }

    @Test
    void cubeFlatOnOneAxisHasItsFourRectangleEdges() {
        float[] out = buffer();
        assertEquals(4, CubeEdges.edges(0, 0, 0, 16, 16, 0, IDENTITY, out, 0));
        for (int s = 0; s < 4; s++) {
            assertEquals(0f, out[s * 6 + 2]);
            assertEquals(0f, out[s * 6 + 5]);
        }
    }

    @Test
    void cubeFlatOnTwoAxesHasNone() {
        assertEquals(0, CubeEdges.edges(0, 0, 0, 16, 0, 0, IDENTITY, buffer(), 0));
        assertEquals(0, CubeEdges.edges(4, 4, 4, 4, 4, 4, IDENTITY, buffer(), 0));
    }

    @Test
    void centredCubeHasOneBlockEdgesAtHalfABlock() {
        float[] out = buffer();
        int count = CubeEdges.edges(-8, -8, -8, 8, 8, 8, IDENTITY, out, 0);
        assertEquals(12, count);
        for (int s = 0; s < count; s++) {
            int i = s * 6;
            float length = new Vector3f(out[i + 3] - out[i], out[i + 4] - out[i + 1], out[i + 5] - out[i + 2]).length();
            assertEquals(1f, length, 1e-6f);
            for (int k = 0; k < 6; k++) assertEquals(0.5f, Math.abs(out[i + k]), 1e-6f);
        }
    }

    @Test
    void poseTranslationMovesThePoints() {
        float[] out = buffer();
        int count = CubeEdges.edges(0, 0, 0, 16, 16, 16, new Matrix4f().translation(10, 20, 30), out, 0);
        assertEquals(12, count);
        for (int s = 0; s < count; s++) {
            for (int p = 0; p < 2; p++) {
                int i = s * 6 + p * 3;
                assertTrue(out[i] == 10f || out[i] == 11f, "x " + out[i]);
                assertTrue(out[i + 1] == 20f || out[i + 1] == 21f, "y " + out[i + 1]);
                assertTrue(out[i + 2] == 30f || out[i + 2] == 31f, "z " + out[i + 2]);
            }
        }
    }

    @Test
    void noEdgeIsWrittenTwice() {
        float[] out = buffer();
        int count = CubeEdges.edges(0, 0, 0, 16, 32, 48, IDENTITY, out, 0);
        Set<String> keys = new HashSet<>();
        for (int s = 0; s < count; s++) {
            int i = s * 6;
            String a = out[i] + "," + out[i + 1] + "," + out[i + 2];
            String b = out[i + 3] + "," + out[i + 4] + "," + out[i + 5];
            keys.add(a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a);
        }
        assertEquals(12, count);
        assertEquals(12, keys.size());
    }

    @Test
    void offsetLeavesTheStartOfTheArrayAlone() {
        float[] out = new float[3 + CubeEdges.MAX_SEGMENTS * CubeEdges.FLOATS_PER_SEGMENT];
        Arrays.fill(out, -1f);
        assertEquals(12, CubeEdges.edges(0, 0, 0, 16, 16, 16, IDENTITY, out, 3));
        assertEquals(-1f, out[0]);
        assertEquals(-1f, out[1]);
        assertEquals(-1f, out[2]);
        assertEquals(0f, out[3]);   // first corner, x = 0
    }

    @Test
    void tooSmallArrayOrBadOffsetThrows() {
        assertThrows(IllegalArgumentException.class, () -> CubeEdges.edges(0, 0, 0, 16, 16, 16, IDENTITY, new float[71], 0));
        assertThrows(IllegalArgumentException.class, () -> CubeEdges.edges(0, 0, 0, 16, 16, 16, IDENTITY, new float[72], 1));
        assertThrows(IllegalArgumentException.class, () -> CubeEdges.edges(0, 0, 0, 16, 16, 16, IDENTITY, new float[100], -1));
    }
}
