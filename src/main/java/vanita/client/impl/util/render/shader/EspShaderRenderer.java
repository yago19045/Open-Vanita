package vanita.client.impl.util.render.shader;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.lwjgl.system.MemoryUtil;
import vanita.client.impl.modules.categories.render.Shader;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.Pipelines;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Optional;

/**
 * Takes over from vanilla's glowing post chain while the Shader is on: the entity outline target
 * holds the targets' silhouettes, and these passes turn them into the effect on the main target.
 * Render thread only.
 *
 * <p>The GPU resources here ({@code configBuffer}, {@code layer}, {@code blurA}, {@code blurB} and
 * the two step buffers) are process-lifetime by design: they are created lazily, resized in place,
 * and are <em>not</em> released on disconnect, on resource reload or when the module is turned off.
 * The steady-state cost is one full-screen RGBA8 target plus two at size x Quality, the same order
 * as a vanilla post chain, and there is no client-side teardown hook to attach a release to. A
 * failed frame does drop the bloom set (see the catch in {@link #render}) so the next frame rebuilds
 * it rather than inheriting a half-built one.</p>
 */
public final class EspShaderRenderer {

    private static final ByteBuffer CONFIG = ByteBuffer.allocateDirect(EspUniforms.SIZE).order(ByteOrder.nativeOrder());
    private static final Vector4f TRANSPARENT = new Vector4f(0f, 0f, 0f, 0f);
    /** One animation cycle; the same period as ColorSetting's rainbow. */
    private static final long CYCLE_MS = 4000L;
    /** A failing pass runs every frame, so its log is throttled to this instead of firing once forever. */
    private static final long FAILURE_LOG_MS = 10_000L;

    private static MappableRingBuffer configBuffer;
    /** Bloom only: the sharp effect at full size, then its blur at size x Quality. */
    private static TextureTarget layer;
    private static TextureTarget blurA;
    private static TextureTarget blurB;
    private static GpuBuffer horizontalStep;
    private static GpuBuffer verticalStep;
    private static int stepWidth = -1;
    private static int stepHeight = -1;
    private static boolean pending;
    private static boolean loggedBroken;
    private static long lastFailureLog;
    private static boolean loggedNoSilhouette;

    private EspShaderRenderer() {}

    /** False while any ESP pipeline fails to compile; the hooks then leave vanilla glowing alone. */
    public static boolean ready() {
        for (RenderPipeline pipeline : Pipelines.ESP_PIPELINES) {
            if (!Pipelines.compiles(pipeline)) {
                if (!loggedBroken) {
                    loggedBroken = true;
                    Log.error("Shader pipeline {} failed to compile, falling back to vanilla glowing", pipeline.getLocation());
                }
                return false;
            }
        }
        return true;
    }

    /** The level pass drew silhouettes this frame. */
    public static void markPending() {
        pending = true;
    }

    public static void discardPending() {
        pending = false;
    }

    /** Whether this frame's silhouettes are already in the outline target, waiting for {@link #render}. */
    public static boolean isPending() {
        return pending;
    }

    public static void render(RenderTarget silhouette, RenderTarget main) {
        if (!pending) return;
        pending = false;
        Shader shader = Shader.INSTANCE;
        if (shader == null) return;
        if (silhouette == null) {
            // The level pass skipped the outline chain for us, so a missing target means nothing gets drawn.
            if (!loggedNoSilhouette) {
                loggedNoSilhouette = true;
                Log.error("Shader pass has no entity outline target; the ESP is not drawn");
            }
            return;
        }
        try {
            GpuTextureView mask = silhouette.getColorTextureView();
            Optional<GpuTextureView> image = shader.image.get() ? ImageTextures.get(shader.file.get()) : Optional.empty();
            GpuBuffer config = writeConfig(shader, main, image.isPresent() ? EspUniforms.FLAG_IMAGE : 0);
            // ImageSampler must always be bound; the mask stands in while FLAG_IMAGE is off.
            GpuTextureView imageView = image.orElse(mask);
            if (shader.mode.get() == Shader.Mode.Bloom) {
                bloom(shader, mask, imageView, main, config);
            } else {
                composite("vanita esp composite", Pipelines.ESP_COMPOSITE, mask, imageView, main.getColorTextureView(), config, false);
            }
            configBuffer.rotate();
        } catch (Throwable t) {
            // Drop the bloom set: a half-built one would NPE every later frame straight back in here,
            // turning a transient failure into a permanent one.
            dropBloomTargets();
            long now = System.currentTimeMillis();
            if (now - lastFailureLog >= FAILURE_LOG_MS) {
                lastFailureLog = now;
                Log.error("Shader pass failed", t);
            }
        }
    }

    /**
     * Releases and nulls the bloom set so the next frame builds it again. The targets are freed, not
     * just dropped: nothing in RenderTarget reclaims its textures, so a failure that repeats every
     * frame would otherwise leak a full set per frame. Releasing must not throw out of the catch.
     */
    private static void dropBloomTargets() {
        destroyQuietly(layer);
        destroyQuietly(blurA);
        destroyQuietly(blurB);
        layer = null;
        blurA = null;
        blurB = null;
        closeQuietly(horizontalStep);
        closeQuietly(verticalStep);
        horizontalStep = null;
        verticalStep = null;
        stepWidth = -1;
        stepHeight = -1;
    }

    private static void closeQuietly(GpuBuffer buffer) {
        if (buffer == null) return;
        try {
            buffer.close();
        } catch (Throwable ignored) {
            // Already recovering from a failure; a failed release must not escape into the render hook.
        }
    }

    private static void destroyQuietly(RenderTarget target) {
        if (target == null) return;
        try {
            target.destroyBuffers();
        } catch (Throwable ignored) {
            // Already recovering from a failure; a failed release must not escape into the render hook.
        }
    }

    private static void bloom(Shader shader, GpuTextureView mask, GpuTextureView image, RenderTarget main, GpuBuffer config) {
        ensureBloomTargets(main.width, main.height, shader.glowQuality.getFloat());
        composite("vanita esp bloom layer", Pipelines.ESP_COMPOSITE_LAYER, mask, image, layer.getColorTextureView(), config, true);
        blur(layer.getColorTextureView(), blurA, horizontalStep);
        blur(blurA.getColorTextureView(), blurB, verticalStep);
        blit(layer.getColorTextureView(), blurB.getColorTextureView(), main.getColorTextureView(), config);
    }

    /** Created once, resized when the window or Quality changes. */
    private static void ensureBloomTargets(int width, int height, float quality) {
        int blurWidth = Math.max(1, Math.round(width * quality));
        int blurHeight = Math.max(1, Math.round(height * quality));
        if (layer == null) {
            layer = new TextureTarget("vanita esp layer", width, height, GpuFormat.RGBA8_UNORM, null);
        } else if (layer.width != width || layer.height != height) {
            layer.resize(width, height);
        }
        if (blurA == null) {
            // Both from locals: assigning blurA first would leave a half-built pair that this branch
            // never retries, and every later frame would NPE on blurB.
            TextureTarget a = new TextureTarget("vanita esp blur a", blurWidth, blurHeight, GpuFormat.RGBA8_UNORM, null);
            TextureTarget b;
            try {
                b = new TextureTarget("vanita esp blur b", blurWidth, blurHeight, GpuFormat.RGBA8_UNORM, null);
            } catch (Throwable t) {
                // a is not in a field yet, so dropBloomTargets cannot reach it: free it here.
                destroyQuietly(a);
                throw t;
            }
            blurA = a;
            blurB = b;
        } else if (blurA.width != blurWidth || blurA.height != blurHeight) {
            blurA.resize(blurWidth, blurHeight);
            blurB.resize(blurWidth, blurHeight);
        }
        if (blurWidth != stepWidth || blurHeight != stepHeight) {
            if (horizontalStep != null) horizontalStep.close();
            if (verticalStep != null) verticalStep.close();
            // One texel of the reduced target per tap.
            horizontalStep = stepBuffer("vanita esp blur h", 1f / blurWidth, 0f);
            verticalStep = stepBuffer("vanita esp blur v", 0f, 1f / blurHeight);
            stepWidth = blurWidth;
            stepHeight = blurHeight;
        }
    }

    private static GpuBuffer stepBuffer(String label, float x, float y) {
        ByteBuffer data = ByteBuffer.allocateDirect(EspUniforms.BLUR_SIZE).order(ByteOrder.nativeOrder());
        EspUniforms.writeBlur(data, x, y);
        return RenderSystem.getDevice().createBuffer(() -> label, GpuBuffer.USAGE_UNIFORM, data);
    }

    private static GpuBuffer writeConfig(Shader shader, RenderTarget target, int extraFlags) {
        int flags = extraFlags
                | (shader.inner.get() ? EspUniforms.FLAG_INNER : 0)
                | (shader.smooth.get() ? EspUniforms.FLAG_SMOOTH : 0);
        EspUniforms.write(CONFIG, new EspUniforms.Values(
                shader.fill.get().getRGB(), shader.outline.get().getRGB(),
                target.width, target.height,
                (System.currentTimeMillis() % CYCLE_MS) / 1000f,
                shader.lineWidth.getFloat(),
                shader.mode.get().ordinal(), flags,
                shader.decoratorType.get().ordinal(), shader.decoratorRadius.getFloat(),
                shader.decoratorAlpha.getFloat(), shader.glowWeight.getFloat()));
        if (configBuffer == null) {
            configBuffer = new MappableRingBuffer(() -> "vanita esp config",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE, EspUniforms.SIZE);
        }
        GpuBuffer buffer = configBuffer.currentBuffer();
        try (var view = buffer.map(0L, EspUniforms.SIZE, false, true)) {
            MemoryUtil.memCopy(CONFIG, view.data());
        }
        return buffer;
    }

    private static void composite(String label, RenderPipeline pipeline, GpuTextureView silhouette, GpuTextureView image,
                                  GpuTextureView target, GpuBuffer config, boolean clear) {
        Optional<Vector4fc> clearColor = clear ? Optional.of(TRANSPARENT) : Optional.empty();
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> label, target, clearColor)) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", silhouette, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("ImageSampler", image, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("EspConfig", config);
            pass.draw(3, 1, 0, 0);
        }
    }

    private static void blur(GpuTextureView source, RenderTarget dest, GpuBuffer step) {
        Optional<Vector4fc> clearColor = Optional.of(TRANSPARENT);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "vanita esp blur", dest.getColorTextureView(), clearColor)) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.ESP_BLUR));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", source, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("EspBlur", step);
            pass.draw(3, 1, 0, 0);
        }
    }

    private static void blit(GpuTextureView sharp, GpuTextureView glow, GpuTextureView target, GpuBuffer config) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "vanita esp blit", target, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.ESP_BLIT));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", sharp, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("GlowSampler", glow, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("EspConfig", config);
            pass.draw(3, 1, 0, 0);
        }
    }
}
