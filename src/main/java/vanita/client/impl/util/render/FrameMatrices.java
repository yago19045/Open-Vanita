package vanita.client.impl.util.render;

import org.joml.Matrix4f;

/**
 * Holds the final world projection captured when GameRenderer uploads it.
 * {@code GameRenderer.getProjectionMatrix(float)} is only the base perspective; renderLevel multiplies in the
 * view bobbing, hurt and portal effects and then uploads it to the GPU ({@code levelProjectionMatrixBuffer.getBuffer}
 * handed to {@code RenderSystem.setProjectionMatrix}). That uploaded copy is a GPU buffer slice and cannot be read
 * back on the CPU, so the capture mixin stores the final {@code Matrix4f} before it is uploaded. Using the base one
 * for CPU-side line projection would detach overlays from the world.
 * 26.3 depth is reversed (depth clears to 0 and tests GEQUAL): near has the larger NDC z.
 *
 * <p>Writes happen once per frame on the render thread; reads may come from
 * any thread that observes a frame's render event. The field is
 * {@code volatile} to give a consistent Matrix4f reference across threads —
 * callers must treat the returned matrix as immutable (copy before mutating).
 */
public final class FrameMatrices {

    private static volatile Matrix4f projection;
    private static volatile Matrix4f guiViewProjection;

    private FrameMatrices() {}

    /**
     * @return a copy of this frame's projection * bobbing * view rotation, captured while GameRenderer renders
     * the frame (before Render2DEvent), or {@code null} before the first frame.
     */
    public static Matrix4f getGuiViewProjection() {
        Matrix4f m = guiViewProjection;
        return m == null ? null : new Matrix4f(m);
    }

    public static void setGuiViewProjection(Matrix4f matrix) {
        guiViewProjection = matrix == null ? null : new Matrix4f(matrix);
    }

    /** @return a copy of the last captured projection matrix, or {@code null} if no frame has rendered yet. */
    public static Matrix4f getProjection() {
        Matrix4f p = projection;
        return p == null ? null : new Matrix4f(p);
    }

    /** Store the final projection uploaded during {@code GameRenderer#renderLevel}. */
    public static void setProjection(Matrix4f matrix) {
        projection = matrix == null ? null : new Matrix4f(matrix);
    }
}
