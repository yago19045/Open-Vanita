package vanita.client.impl.util.render.shader;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import vanita.client.impl.modules.categories.render.Shader;
import vanita.client.impl.util.log.Log;
import vanita.client.mixin.LevelRendererAccessor;

import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Shader Hands: puts the first-person hand and held item into the entity outline target so the
 * ESP composites them with the entities. Vanilla never runs the outline phase of the hand's feature
 * frame, so {@link #onHandFeaturesRendered} runs it right after GameRenderer.renderItemInHand draws the hand's
 * features, before that frame closes: between the level pass (which already wrote this frame's
 * silhouettes) and blitEntityOutline (which composites them).
 * Render thread only. Inert unless {@link #enabled()}.
 */
public final class HandOutline {

    /** LevelRenderer clears the outline target to ZERO_CLEAR_COLOR (transparent black). */
    private static final Vector4fc CLEAR_COLOR = new Vector4f(0f);
    private static final long FAILURE_LOG_MS = 10_000L;

    /** True while FirstPersonHandsAndItemsRenderer.submitHandsWithItems runs with the Hands effect enabled. */
    private static boolean submitting;
    /** Set just before the hand's renderAllFeatures; consumed by {@link #onHandFeaturesRendered}. */
    private static boolean flushArmed;
    private static long lastFailureLog;

    private HandOutline() {}

    public static boolean enabled() {
        return Shader.active() && Shader.INSTANCE.hands.get() && EspShaderRenderer.ready();
    }

    /** Evaluated once per hand submit, so each submitted part does not re-check the pipelines. */
    public static void beginSubmit() {
        submitting = enabled();
    }

    public static void endSubmit() {
        submitting = false;
    }

    /** The outline colour for a hand submit: any non-zero value enqueues it into the outline phase. */
    public static int outlineColor(int original) {
        return submitting ? 0xFFFFFF : original;
    }

    public static void armFlush() {
        flushArmed = enabled();
    }

    /**
     * Once per frame, at blitEntityOutline: drops flags an exception between set and consume would
     * otherwise carry into a later frame.
     */
    public static void resetFrame() {
        submitting = false;
        flushArmed = false;
    }

    /**
     * Runs after the hand's features are drawn, before its frame closes; must never throw out of the render hook.
     * Takes the hand's prepared frame, whose outline phase vanilla never executes.
     */
    public static void onHandFeaturesRendered(FeatureRenderDispatcher.PreparedFrame frame) {
        // The hand's features are drawn: its submit is over, even one that threw before its RETURN inject.
        submitting = false;
        boolean armed = flushArmed;
        flushArmed = false;
        if (!armed) return;
        try {
            if (!frame.hasAnyOutline()) return;
            Minecraft mc = Minecraft.getInstance();
            RenderTarget target = ((LevelRendererAccessor) mc.levelRenderer).getEntityOutlineTargetField();
            if (target == null) return;
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            if (!EspShaderRenderer.isPending()) {
                // No entity silhouettes this frame: the target may still hold an older frame's pixels.
                encoder.clearColorTexture(target.getColorTexture(), CLEAR_COLOR);
            }
            // Keeps the entities' silhouettes. 26.3's outline target has no depth attachment (vanilla's outline
            // pass binds none), so their depth cannot occlude the hand. The pass names its target, so the accessor
            // override 1.21.11 needed to reach the target from the render types has nothing left to do.
            try (RenderPass pass = encoder.createRenderPass(() -> "vanita hand outline", target.getColorTextureView(),
                    Optional.empty(), null, OptionalDouble.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                frame.executeOutline(pass);
            }
            EspShaderRenderer.markPending();
        } catch (Throwable t) {
            long now = System.currentTimeMillis();
            if (now - lastFailureLog >= FAILURE_LOG_MS) {
                lastFailureLog = now;
                Log.error("Shader hand pass failed", t);
            }
        }
    }
}
