package vanita.client.impl.util.render;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Shared antialiased world-overlay lines. Use one batch per group of segments. */
public final class LineRenderer implements AutoCloseable {
    private final BufferBuilder buffer;
    private final Matrix4f transform;
    private final Vec3 camera;
    private final RenderPipeline pipeline;
    private final RenderTarget target;
    private final boolean depth;
    private final int width;
    private final int height;
    private boolean closed;

    private LineRenderer(PoseStack stack, RenderPipeline pipeline, RenderTarget target, boolean depth) {
        this.pipeline = pipeline;
        this.target = target;
        this.depth = depth;
        camera = MC.gameRenderer.mainCamera().position();
        width = target.width;
        height = target.height;
        Matrix4f projection = FrameMatrices.getProjection();
        transform = projection == null ? null
                : projection.mul(RenderSystem.getModelViewMatrixCopy()).mul(stack.last().pose());
        buffer = new BufferBuilder(Drawer.allocator(), pipeline.getPrimitiveTopology(), Pipelines.LINE_AA_VERTEX_FORMAT);
    }

    /** Call during Render3DEvent; close the batch before beginning another draw. */
    public static LineRenderer begin(PoseStack stack) {
        return begin(stack, Pipelines.LINE_AA_PIPELINE, MC.gameRenderer.mainRenderTarget(), false);
    }

    /**
     * {@code pipeline} is one of the LINE_AA pipelines (Pipelines.linePipeline); {@code depth} binds
     * {@code target}'s depth and must be true exactly for the depth-testing ones.
     */
    public static LineRenderer begin(PoseStack stack, RenderPipeline pipeline, RenderTarget target, boolean depth) {
        return new LineRenderer(stack, pipeline, target, depth);
    }

    /** World coordinates, ARGB color, width in physical framebuffer pixels (minimum 1). */
    public void line(double ax, double ay, double az, double bx, double by, double bz,
                     int argb, float widthPx) {
        line(ax, ay, az, bx, by, bz, argb, argb, widthPx);
    }

    /** World-space line with independently colored endpoints. */
    public void line(double ax, double ay, double az, double bx, double by, double bz,
                     int startArgb, int endArgb, float widthPx) {
        segment((float) (ax - camera.x), (float) (ay - camera.y), (float) (az - camera.z),
                (float) (bx - camera.x), (float) (by - camera.y), (float) (bz - camera.z), startArgb, endArgb, widthPx);
    }

    /** Like {@link #line}, with coordinates already relative to the camera. */
    public void segment(float ax, float ay, float az, float bx, float by, float bz, int argb, float widthPx) {
        segment(ax, ay, az, bx, by, bz, argb, argb, widthPx);
    }

    /** A segment of a closed path; all lines use butt ends so joins do not overdraw. */
    public void joinedLine(double ax, double ay, double az, double bx, double by, double bz,
                           int argb, float widthPx) {
        line(ax, ay, az, bx, by, bz, argb, widthPx);
    }

    private void segment(float ax, float ay, float az, float bx, float by, float bz,
                         int startArgb, int endArgb, float widthPx) {
        if (closed) throw new IllegalStateException("Line batch already closed");
        if (transform == null || ((startArgb | endArgb) >>> 24) == 0) return;
        Vector3f[] quad = LineExtrusion.extrudeScreen(new Vector3f(ax, ay, az), new Vector3f(bx, by, bz), transform,
                width, height, widthPx, RenderSystem.getDevice().getDeviceInfo().isZZeroToOne());
        if (quad.length == 0) return;
        vertex(quad[0], startArgb, 0, 1);
        vertex(quad[1], startArgb, 0, -1);
        vertex(quad[2], endArgb, 0, -1);
        vertex(quad[3], endArgb, 0, 1);
    }

    /** The twelve edges of {@code box}. */
    public void box(AABB box, int argb, float widthPx) {
        gradientBox(box, argb, argb, widthPx);
    }

    /** Twelve edges fading vertically from bottomArgb to topArgb. */
    public void gradientBox(AABB box, int bottomArgb, int topArgb, float widthPx) {
        double x1 = box.minX, y1 = box.minY, z1 = box.minZ;
        double x2 = box.maxX, y2 = box.maxY, z2 = box.maxZ;
        line(x1, y1, z1, x2, y1, z1, bottomArgb, widthPx);
        line(x1, y2, z1, x2, y2, z1, topArgb, widthPx);
        line(x1, y1, z2, x2, y1, z2, bottomArgb, widthPx);
        line(x1, y2, z2, x2, y2, z2, topArgb, widthPx);

        line(x1, y1, z1, x1, y2, z1, bottomArgb, topArgb, widthPx);
        line(x2, y1, z1, x2, y2, z1, bottomArgb, topArgb, widthPx);
        line(x1, y1, z2, x1, y2, z2, bottomArgb, topArgb, widthPx);
        line(x2, y1, z2, x2, y2, z2, bottomArgb, topArgb, widthPx);

        line(x1, y1, z1, x1, y1, z2, bottomArgb, widthPx);
        line(x2, y1, z1, x2, y1, z2, bottomArgb, widthPx);
        line(x1, y2, z1, x1, y2, z2, topArgb, widthPx);
        line(x2, y2, z1, x2, y2, z2, topArgb, widthPx);
    }

    private void vertex(Vector3f point, int argb, float u, float v) {
        buffer.addVertex(point.x, point.y, point.z).setColor(argb).setUv(u, v);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        MeshData mesh = buffer.build();
        if (mesh != null) Drawer.draw(pipeline, mesh, target, depth);
    }
}
