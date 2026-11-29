package vanita.client.impl.util.render.chams;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.Pipelines;
import vanita.client.impl.util.render.shader.EspUniforms;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Chams Bloom: with Bloom on, the Chams passes are drawn a second time into a screen-size layer, and the
 * Render3DEvent adds the layer's blur onto the main target. Client thread.
 *
 * <p>Like EspShaderRenderer's bloom set, the targets and buffers live for the whole process: created
 * lazily, resized in place, and dropped only after a failure so the next frame builds them again.</p>
 */
public final class ChamsBloom {
    /**
     * The order the layer's models are submitted to. A collection of its own, so MixinPreparedFrame can hold its
     * solid phase back from the main pass; far above every order vanilla and Chams use.
     */
    public static final int ORDER = 1 << 20;

    /** Clear colour: transparent black. */
    private static final Vector4f TRANSPARENT = new Vector4f(0f, 0f, 0f, 0f);

    private static TextureTarget layer;
    private static TextureTarget blurA;
    private static TextureTarget blurB;
    /** Most uniform sets kept; Chams, HoleESP and CrystalCircle each composite with their own. */
    private static final int MAX_UNIFORM_SETS = 8;

    /** The blur size and the settings one composite is made with. */
    record UniformKey(int width, int height, float radius, float factor, float overlap) {}

    private record Uniforms(GpuBuffer horizontal, GpuBuffer vertical, GpuBuffer config) {
        void close() {
            closeQuietly(horizontal);
            closeQuietly(vertical);
            closeQuietly(config);
        }
    }

    /**
     * One set per caller's settings, kept across frames: rebuilding a shared set whenever the next caller's settings
     * differ closed a buffer a pass of the same frame still read, and the glow dropped out on those frames.
     */
    private static final Map<UniformKey, Uniforms> uniforms = new LinkedHashMap<>();
    /** Sets let go of this frame, closed at the start of the next one rather than under a pass that reads them. */
    private static final List<Uniforms> retired = new ArrayList<>();
    /** The layer was cleared this frame and may hold something to composite. */
    private static boolean used;
    /** After a failure, the rest of the frame's passes go to the main target without rebuilding the layer. */
    private static boolean failedThisFrame;
    private static boolean loggedFailure;

    private ChamsBloom() {}

    /** Start of the level extraction (LevelExtractor, before extractVisibleEntities): the layer starts the frame unused. */
    public static void beginFrame() {
        for (Uniforms set : retired) set.close();
        retired.clear();
        used = false;
        failedThisFrame = false;
    }

    /**
     * The layer, the size of the main target. Its first use in a frame clears it and, with XQZ off, copies
     * the main depth so walls still hide the glow. On failure the passes go to the main target instead.
     */
    public static RenderTarget layer() {
        RenderTarget main = MC.gameRenderer.mainRenderTarget();
        if (failedThisFrame) return main;
        try {
            if (layer == null) {
                layer = new TextureTarget("vanita chams layer", main.width, main.height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
            } else if (layer.width != main.width || layer.height != main.height) {
                layer.resize(main.width, main.height);
            }
            if (!used) {
                RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                        layer.getColorTexture(), TRANSPARENT, layer.getDepthTexture(), 0.0); // reversed depth: 0 is far
                // No depth copy: the Chams always show through walls, and so does their glow.
                used = true;
            }
            return layer;
        } catch (Throwable t) {
            dropTargets();
            used = false;
            failedThisFrame = true;
            logFailure(t);
            return main;
        }
    }

    /**
     * From LevelRenderer.executeOutline, with the main passes closed: draws the frame's held Chams models into the
     * layer, in a pass of its own. Must never throw out of the render hook.
     */
    public static void drawLayer(FeatureRenderDispatcher.PreparedFrame frame) {
        ChamsLayerFrame held = (ChamsLayerFrame) frame;
        if (!held.vanita$hasChamsLayer()) return;
        try {
            RenderTarget target = layer();
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "vanita chams layer",
                    target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                held.vanita$executeChamsLayer(pass);
            }
        } catch (Throwable t) {
            dropTargets();
            used = false;
            failedThisFrame = true;
            logFailure(t);
        }
    }

    /** From the Render3DEvent, after the wireframe: blur the layer and add it onto the main target. */
    public static void composite(float radius, float factor, float overlap) {
        if (!used) return;
        try {
            RenderTarget main = MC.gameRenderer.mainRenderTarget();
            ensureBlurTargets(Math.max(1, main.width / 2), Math.max(1, main.height / 2));
            Uniforms set = uniforms(new UniformKey(blurA.width, blurA.height, radius, factor, overlap));
            blur(layer.getColorTextureView(), blurA, set.horizontal());
            blur(blurA.getColorTextureView(), blurB, set.vertical());
            blit(layer.getColorTextureView(), blurB.getColorTextureView(), main.getColorTextureView(), set.config());
        } catch (Throwable t) {
            dropTargets();
            logFailure(t);
        } finally {
            used = false;
        }
    }

    /** Half the screen size: created once, resized when the window changes. */
    private static void ensureBlurTargets(int width, int height) {
        if (blurA == null) {
            // Both from locals: a half-built pair in the fields would NPE every later frame.
            TextureTarget a = new TextureTarget("vanita chams blur a", width, height, GpuFormat.RGBA8_UNORM, null);
            TextureTarget b;
            try {
                b = new TextureTarget("vanita chams blur b", width, height, GpuFormat.RGBA8_UNORM, null);
            } catch (Throwable t) {
                destroyQuietly(a);
                throw t;
            }
            blurA = a;
            blurB = b;
        } else if (blurA.width != width || blurA.height != height) {
            blurA.resize(width, height);
            blurB.resize(width, height);
        }
    }

    /** The set for these settings, made on first use; past {@link #MAX_UNIFORM_SETS} the oldest is retired. */
    private static Uniforms uniforms(UniformKey key) {
        Uniforms set = uniforms.get(key);
        if (set != null) return set;
        while (uniforms.size() >= MAX_UNIFORM_SETS) {
            UniformKey oldest = uniforms.keySet().iterator().next();
            retired.add(uniforms.remove(oldest));
        }
        // Radius / 8 texels of the half-size target per tap: the 4 taps on each side reach ±Radius screen pixels.
        float step = key.radius() / 8f;
        GpuBuffer horizontal = null;
        GpuBuffer vertical = null;
        try {
            horizontal = stepBuffer("vanita chams blur h", step / key.width(), 0f);
            vertical = stepBuffer("vanita chams blur v", 0f, step / key.height());
            ByteBuffer data = ByteBuffer.allocateDirect(ChamsBloomUniforms.SIZE).order(ByteOrder.nativeOrder());
            ChamsBloomUniforms.write(data, key.factor(), key.overlap());
            GpuBuffer config = RenderSystem.getDevice().createBuffer(() -> "vanita chams bloom", GpuBuffer.USAGE_UNIFORM, data);
            set = new Uniforms(horizontal, vertical, config);
        } catch (Throwable t) {
            closeQuietly(horizontal);
            closeQuietly(vertical);
            throw t;
        }
        uniforms.put(key, set);
        return set;
    }

    private static GpuBuffer stepBuffer(String label, float x, float y) {
        ByteBuffer data = ByteBuffer.allocateDirect(EspUniforms.BLUR_SIZE).order(ByteOrder.nativeOrder());
        EspUniforms.writeBlur(data, x, y);
        return RenderSystem.getDevice().createBuffer(() -> label, GpuBuffer.USAGE_UNIFORM, data);
    }

    private static void blur(GpuTextureView source, RenderTarget dest, GpuBuffer step) {
        Optional<Vector4fc> clearColor = Optional.of(TRANSPARENT);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "vanita chams blur", dest.getColorTextureView(), clearColor)) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.ESP_BLUR));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", source, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("EspBlur", step);
            pass.draw(3, 1, 0, 0);
        }
    }

    private static void blit(GpuTextureView sharp, GpuTextureView glow, GpuTextureView target, GpuBuffer config) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "vanita chams bloom blit", target, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.CHAMS_BLOOM_BLIT));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", sharp, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("GlowSampler", glow, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("ChamsBloom", config);
            pass.draw(3, 1, 0, 0);
        }
    }

    /**
     * Releases and nulls everything so the next frame builds it again. Nothing in RenderTarget reclaims its
     * textures, so a failure that repeats every frame would otherwise leak a full set per frame.
     */
    private static void dropTargets() {
        destroyQuietly(layer);
        destroyQuietly(blurA);
        destroyQuietly(blurB);
        layer = null;
        blurA = null;
        blurB = null;
        for (Uniforms set : uniforms.values()) set.close();
        uniforms.clear();
        for (Uniforms set : retired) set.close();
        retired.clear();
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

    private static void logFailure(Throwable t) {
        if (loggedFailure) return;
        loggedFailure = true;
        Log.error("Chams bloom failed; the glow is skipped", t);
    }
}
