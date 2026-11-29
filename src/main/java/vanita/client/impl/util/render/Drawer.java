package vanita.client.impl.util.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Optional;
import java.util.OptionalDouble;

public class Drawer {
    private static final ByteBufferBuilder ALLOCATOR = new ByteBufferBuilder(1536);
    private static final Vector4f COLOR_MODULATOR = new Vector4f(1.0F, 1.0F, 1.0F, 1.0F);
    private static final Vector3f MODEL_OFFSET = new Vector3f();
    private static final Matrix4f TEXTURE_MATRIX = new Matrix4f();

    public static ByteBufferBuilder allocator() {
        return ALLOCATOR;
    }

    public static void draw(RenderPipeline pipeline, MeshData mesh) {
        draw(pipeline, mesh, Minecraft.getInstance().gameRenderer.mainRenderTarget(), false);
    }

    /**
     * {@code depth} binds {@code target}'s depth texture, for the pipelines that test depth.
     *
     * <p>Each draw gets its own vertex buffer: a frame has many draws and one submit, and a MappableRingBuffer rotated
     * per draw waits on a fence of the current submit once it wraps, which Vulkan refuses. Closing the buffer after
     * the pass is safe on both backends (Vulkan queues the destruction).</p>
     */
    public static void draw(RenderPipeline pipeline, MeshData mesh, RenderTarget target, boolean depth) {
        try (mesh; GpuBuffer vertices = RenderSystem.getDevice().createBuffer(() -> "vanita vertices", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer())) {
            var drawState = mesh.drawState();
            var sequentialBuffer = RenderSystem.getSequentialBuffer(pipeline.getPrimitiveTopology());
            GpuBuffer indices = sequentialBuffer.getBuffer(drawState.indexCount());
            var indexType = sequentialBuffer.type();

            var dynamicTransforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy(), COLOR_MODULATOR, MODEL_OFFSET, TEXTURE_MATRIX);
            GpuTextureView depthView = depth ? target.getDepthTextureView() : null;

            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "vanita render", target.getColorTextureView(), Optional.empty(), depthView, OptionalDouble.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", dynamicTransforms);
                pass.setVertexBuffer(0, vertices.slice());
                pass.setIndexBuffer(indices, indexType);
                pass.drawIndexed(drawState.indexCount(), 1, 0, 0, 0);
            }
        }
    }
}
