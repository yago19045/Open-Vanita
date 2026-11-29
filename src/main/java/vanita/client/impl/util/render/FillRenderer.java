package vanita.client.impl.util.render;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Translucent world-overlay boxes. Use one batch per group of boxes: each batch is one GPU submission. */
public final class FillRenderer implements AutoCloseable {
    private static final RenderPipeline PIPELINE = Pipelines.GLOBAL_QUADS_PIPELINE;

    private final BufferBuilder buffer;
    private final PoseStack.Pose pose;
    private final Vec3 camera;
    private boolean closed;

    private FillRenderer(PoseStack stack) {
        pose = stack.last();
        camera = MC.gameRenderer.mainCamera().position();
        buffer = new BufferBuilder(Drawer.allocator(), PIPELINE.getPrimitiveTopology(), PIPELINE.getVertexFormatBinding(0));
    }

    /** Call during Render3DEvent; close the batch before beginning another draw. */
    public static FillRenderer begin(PoseStack stack) {
        return new FillRenderer(stack);
    }

    public void box(AABB box, int argb) {
        gradientBox(box, argb, argb);
    }

    /** Side faces blend from {@code bottomArgb} to {@code topArgb}. */
    public void gradientBox(AABB box, int bottomArgb, int topArgb) {
        if (closed) throw new IllegalStateException("Fill batch already closed");
        if ((bottomArgb >>> 24) == 0 && (topArgb >>> 24) == 0) return;
        float x1 = (float) (box.minX - camera.x), y1 = (float) (box.minY - camera.y), z1 = (float) (box.minZ - camera.z);
        float x2 = (float) (box.maxX - camera.x), y2 = (float) (box.maxY - camera.y), z2 = (float) (box.maxZ - camera.z);
        int b = bottomArgb, t = topArgb;

        quad(x1, y1, z1, b, x2, y1, z1, b, x2, y1, z2, b, x1, y1, z2, b);
        quad(x1, y2, z1, t, x1, y2, z2, t, x2, y2, z2, t, x2, y2, z1, t);
        quad(x1, y1, z1, b, x1, y2, z1, t, x2, y2, z1, t, x2, y1, z1, b);
        quad(x2, y1, z1, b, x2, y2, z1, t, x2, y2, z2, t, x2, y1, z2, b);
        quad(x1, y1, z2, b, x2, y1, z2, b, x2, y2, z2, t, x1, y2, z2, t);
        quad(x1, y1, z1, b, x1, y1, z2, b, x1, y2, z2, t, x1, y2, z1, t);
    }

    public void quad(float ax, float ay, float az, int ac, float bx, float by, float bz, int bc,
                      float cx, float cy, float cz, int cc, float dx, float dy, float dz, int dc) {
        buffer.addVertex(pose, ax, ay, az).setColor(ac);
        buffer.addVertex(pose, bx, by, bz).setColor(bc);
        buffer.addVertex(pose, cx, cy, cz).setColor(cc);
        buffer.addVertex(pose, dx, dy, dz).setColor(dc);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        MeshData mesh = buffer.build();
        if (mesh != null) Drawer.draw(PIPELINE, mesh);
    }
}
