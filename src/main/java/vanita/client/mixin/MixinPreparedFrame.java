package vanita.client.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import net.minecraft.client.renderer.oit.OitStage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.util.render.chams.ChamsBloom;
import vanita.client.impl.util.render.chams.ChamsLayerFrame;

import java.util.List;
import java.util.Map;

/**
 * Chams Bloom. 26.3 has no OutputTarget, so a render type cannot pick its target: every phase draws into the pass the
 * LevelRenderer opened. The layer's models go to their own order's solid phase (ChamsSubmit, ChamsRenderTypes). It is
 * held back here from the main pass and drawn by {@link ChamsBloom#drawLayer} into the layer.
 */
@Mixin(FeatureRenderDispatcher.PreparedFrame.class)
public abstract class MixinPreparedFrame implements ChamsLayerFrame {

    @Shadow private FeatureFrameContext context;

    @Shadow private SubmitNodeStorage submitNodeStorage;

    /** Only ever read for the phase's list, whose element type is private to the dispatcher. */
    @Shadow @Final private Map<FeatureRenderPhase<?>, ? extends List<?>> groupsByPhase;

    @Shadow
    private void executePhase(FeatureRenderPhase<?> phase, FeatureFrameContext context, RenderPass renderPass) {}

    /** True only while {@link #vanita$executeChamsLayer} draws the held phase. */
    @Unique
    private boolean vanita$drawingLayer;

    /** The order's collection only exists once something was submitted to it this frame. */
    @Unique
    private FeatureRenderPhase<?> vanita$layerPhase() {
        if (submitNodeStorage == null) return null;
        SubmitNodeCollection collection = submitNodeStorage.getSubmitsPerOrder().get(ChamsBloom.ORDER);
        return collection == null ? null : collection.solid;
    }

    /** Both executePhase overloads end up here; the 3-argument one passes a null stage. */
    @Inject(method = "executePhase(Lnet/minecraft/client/renderer/feature/phase/FeatureRenderPhase;Lnet/minecraft/client/renderer/feature/FeatureFrameContext;Lnet/minecraft/client/renderer/oit/OitStage;Lcom/mojang/renderpearl/api/commands/RenderPass;)V",
            at = @At("HEAD"), cancellable = true)
    private void vanita$holdChamsLayer(FeatureRenderPhase<?> phase, FeatureFrameContext context, OitStage stage, RenderPass renderPass, CallbackInfo ci) {
        if (!vanita$drawingLayer && phase == vanita$layerPhase()) ci.cancel();
    }

    @Override
    public boolean vanita$hasChamsLayer() {
        FeatureRenderPhase<?> phase = vanita$layerPhase();
        if (phase == null) return false;
        List<?> groups = groupsByPhase.get(phase);
        return groups != null && !groups.isEmpty();
    }

    @Override
    public void vanita$executeChamsLayer(RenderPass renderPass) {
        vanita$drawingLayer = true;
        try {
            executePhase(vanita$layerPhase(), context, renderPass);
        } finally {
            vanita$drawingLayer = false;
        }
    }
}
