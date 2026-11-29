package vanita.client.impl.util.render.chams;

import com.mojang.renderpearl.api.commands.RenderPass;

/** Implemented on FeatureRenderDispatcher.PreparedFrame by MixinPreparedFrame: the frame's held Chams Bloom models. */
public interface ChamsLayerFrame {

    /** Whether this frame has models held back for the Bloom layer. */
    boolean vanita$hasChamsLayer();

    /** Draws the held models into the given pass. */
    void vanita$executeChamsLayer(RenderPass renderPass);
}
