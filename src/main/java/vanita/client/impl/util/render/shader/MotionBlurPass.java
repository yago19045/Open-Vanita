package vanita.client.impl.util.render.shader;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.Pipelines;

import java.nio.ByteBuffer;
import java.util.Optional;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * MotionBlur's screen pass, after the level and before the hand: every pixel is sent back to where the last frame's
 * camera saw it, and the frame is smeared along that motion (motion_blur.fsh). Client thread.
 *
 * <p>Like ChamsBloom, the copy target and the uniform buffer live for the whole process: created lazily, resized in
 * place, and dropped only after a failure so the next frame builds them again.</p>
 */
public final class MotionBlurPass {
    /** std140 MotionBlurConfig: mat4, vec2, float, three ints (88 bytes), rounded up to 16. */
    private static final int UBO_SIZE = 96;
    /** A camera jump longer than this between two frames is a teleport, not motion: that frame is left sharp. */
    private static final double MAX_JUMP_SQ = 8.0 * 8.0;

    /** This frame's projection without bobbing, from GameRenderer.renderLevel; the hand-held bob would blur too. */
    private static final Matrix4f projection = new Matrix4f();
    private static boolean hasProjection;

    private static final Matrix4f previousView = new Matrix4f();
    private static final Matrix4f previousProjection = new Matrix4f();
    private static Vec3 previousCamera;
    private static Object previousLevel;

    private static TextureTarget copy;
    private static GpuBuffer config;
    private static boolean loggedBroken;
    private static boolean loggedFailure;

    private MotionBlurPass() {}

    public static void captureProjection(Matrix4f matrix) {
        projection.set(matrix);
        hasProjection = true;
    }

    /** Forgets the last frame, so the next one is drawn sharp and only sets up the one after. */
    public static void reset() {
        previousCamera = null;
        previousLevel = null;
    }

    /**
     * Blurs the main target by the camera's motion since the last call. {@code view} is the camera rotation the level
     * was drawn with; {@code camera} its position. The first frame, a new level or a teleport only record the camera.
     */
    public static void render(Matrix4f view, Vec3 camera, float strength, int samples, boolean centered, boolean useDepth) {
        if (!hasProjection) return;
        boolean continuous = previousCamera != null && previousLevel == MC.level
                && camera.distanceToSqr(previousCamera) < MAX_JUMP_SQ;
        try {
            if (continuous && ready()) draw(view, camera, strength, samples, centered, useDepth);
        } catch (Throwable t) {
            drop();
            logFailure(t);
        } finally {
            previousView.set(view);
            previousProjection.set(projection);
            previousCamera = camera;
            previousLevel = MC.level;
        }
    }

    private static boolean ready() {
        if (Pipelines.compiles(Pipelines.MOTION_BLUR)) return true;
        if (!loggedBroken) {
            loggedBroken = true;
            Log.error("Motion blur pipeline {} failed to compile; the blur is skipped", Pipelines.MOTION_BLUR.getLocation());
        }
        return false;
    }

    private static void draw(Matrix4f view, Vec3 camera, float strength, int samples, boolean centered, boolean useDepth) {
        RenderTarget main = MC.gameRenderer.mainRenderTarget();
        int width = main.width;
        int height = main.height;
        if (copy == null) {
            copy = new TextureTarget("vanita motion blur", width, height, GpuFormat.RGBA8_UNORM, null);
        } else if (copy.width != width || copy.height != height) {
            copy.resize(width, height);
        }
        if (config == null) {
            config = RenderSystem.getDevice().createBuffer(() -> "vanita motion blur",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, UBO_SIZE);
        }

        // This frame's screen position back to the camera, moved to the last frame's camera, then onto its screen.
        // The camera's move is taken in doubles, so the matrices only ever hold small numbers.
        Matrix4f reproject = new Matrix4f(previousProjection)
                .mul(previousView)
                .translate((float) (camera.x - previousCamera.x), (float) (camera.y - previousCamera.y), (float) (camera.z - previousCamera.z))
                .mul(new Matrix4f(view).invert())
                .mul(new Matrix4f(projection).invert());

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = Std140Builder.onStack(stack, UBO_SIZE)
                    .putMat4f(reproject)
                    .putVec2(width, height)
                    .putFloat(strength)
                    .putInt(samples)
                    .putInt(centered ? 1 : 0)
                    .putInt(useDepth ? 1 : 0)
                    .get();
            encoder.writeToBuffer(config.slice(), data);
        }
        // The pass reads the frame it overwrites, so it reads a copy.
        encoder.copyTextureToTexture(main.getColorTexture(), copy.getColorTexture(), 0, 0, 0, 0, 0, width, height);
        try (RenderPass pass = encoder.createRenderPass(() -> "vanita motion blur", main.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.MOTION_BLUR));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", copy.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("DepthSampler", main.getDepthTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("MotionBlurConfig", config);
            pass.draw(3, 1, 0, 0);
        }
    }

    /** Releases and nulls both, so the next frame builds them again instead of leaking a set per failing frame. */
    private static void drop() {
        try {
            if (copy != null) copy.destroyBuffers();
        } catch (Throwable ignored) {
            // Already recovering from a failure; a failed release must not escape into the render hook.
        }
        try {
            if (config != null) config.close();
        } catch (Throwable ignored) {
            // Same as above.
        }
        copy = null;
        config = null;
    }

    private static void logFailure(Throwable t) {
        if (loggedFailure) return;
        loggedFailure = true;
        Log.error("Motion blur failed; the frame is left sharp", t);
    }
}
