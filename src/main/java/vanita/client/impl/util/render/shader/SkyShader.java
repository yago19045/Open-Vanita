package vanita.client.impl.util.render.shader;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import org.lwjgl.system.MemoryStack;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.Pipelines;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Skybox's sky shader: one of Mio's full-screen sky shaders drawn over the cleared main target, before the world.
 * Client thread. A shader that does not compile is skipped for the session (the vanilla sky stays) and logged once.
 *
 * <p>The heavy skies march through noise dozens of times per pixel, so they can be drawn into a smaller target and
 * stretched over the screen: {@code divisor} 1 draws straight onto the main target, 2 and 4 draw at half and a
 * quarter of its size.</p>
 */
public final class SkyShader {
    private static final int UBO_SIZE = 48;

    private static TextureTarget small;
    private static GpuBuffer config;
    private static final Set<RenderPipeline> failed = new HashSet<>();
    private static boolean blitFailed;
    private static long lastNanos;
    private static float seconds;

    private SkyShader() {}

    /** Whether the preset can be drawn: its pipeline, and the blit when it is drawn smaller, compile. */
    public static boolean available(SkyPreset preset, int divisor) {
        RenderPipeline pipeline = Pipelines.sky(preset);
        if (failed.contains(pipeline)) return false;
        if (!Pipelines.compiles(pipeline)) {
            failed.add(pipeline);
            Log.error("Sky shader {} failed to compile; the vanilla sky stays", pipeline.getLocation());
            return false;
        }
        if (divisor <= 1) return true;
        if (blitFailed) return false;
        if (!Pipelines.compiles(Pipelines.SKY_BLIT)) {
            blitFailed = true;
            Log.error("Sky blit pipeline {} failed to compile; the sky shader is drawn at full size only", Pipelines.SKY_BLIT.getLocation());
            return false;
        }
        return true;
    }

    /**
     * Draws the preset over {@code main}. {@code tint} multiplies the shader's colours (alpha included, as the
     * shaders that read it do); {@code yaw}, {@code pitch} and {@code fov} are the camera's, which {@link SkyPreset#pan} turns
     * into the pixels the sky is shifted by, scaled by {@code parallax}; {@code speed} scales the shader's clock.
     */
    public static void draw(RenderTarget main, SkyPreset preset, int divisor, int tint, float yaw, float pitch,
                            float fov, float parallax, float speed) {
        if (!available(preset, divisor)) return;
        long now = System.nanoTime();
        if (lastNanos != 0L) seconds += Math.min((now - lastNanos) / 1.0e9f, 0.25f) * speed;
        lastNanos = now;
        try {
            int width = size(main.width, divisor);
            int height = size(main.height, divisor);
            RenderTarget out = main;
            if (divisor > 1) {
                if (small == null) small = new TextureTarget("vanita sky shader", width, height, GpuFormat.RGBA8_UNORM, null);
                else if (small.width != width || small.height != height) small.resize(width, height);
                out = small;
            }
            if (config == null) {
                config = RenderSystem.getDevice().createBuffer(() -> "vanita sky shader",
                        GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, UBO_SIZE);
            }
            float[] mouse = preset.rest(width, height);
            float[] pan = SkyPreset.pan(yaw, pitch, fov, height, parallax);
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                ByteBuffer data = Std140Builder.onStack(stack, UBO_SIZE)
                        .putVec4(((tint >> 16) & 0xFF) / 255f, ((tint >> 8) & 0xFF) / 255f, (tint & 0xFF) / 255f, ((tint >>> 24) & 0xFF) / 255f)
                        .putVec4(width, height, mouse[0], mouse[1])
                        .putVec4(seconds, 1f, pan[0], pan[1])
                        .get();
                encoder.writeToBuffer(config.slice(), data);
            }
            try (RenderPass pass = encoder.createRenderPass(() -> "vanita sky shader", out.getColorTextureView(), Optional.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.sky(preset)));
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("SkyConfig", config);
                pass.draw(3, 1, 0, 0);
            }
            if (divisor > 1) {
                try (RenderPass pass = encoder.createRenderPass(() -> "vanita sky blit", main.getColorTextureView(), Optional.empty())) {
                    pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.SKY_BLIT));
                    RenderSystem.bindDefaultUniforms(pass);
                    pass.setUniform("InSampler", small.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                    pass.draw(3, 1, 0, 0);
                }
            }
        } catch (Throwable t) {
            failed.add(Pipelines.sky(preset));
            Log.error("Sky shader " + preset.file() + " failed; the vanilla sky stays", t);
        }
    }

    /** A target size {@code divisor} times smaller than {@code full}, at least 1. */
    static int size(int full, int divisor) {
        return Math.max(1, full / Math.max(1, divisor));
    }
}
