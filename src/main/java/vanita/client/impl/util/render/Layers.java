package vanita.client.impl.util.render;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;

import static vanita.client.impl.util.render.Pipelines.GLOBAL_QUADS_PIPELINE;

public class Layers {
    private static final RenderType GLOBAL_QUADS = RenderType.create("global_fill",
            RenderSetup.builder(GLOBAL_QUADS_PIPELINE).createRenderSetup());

    public static RenderType quads() {
        return GLOBAL_QUADS;
    }

    // World lines use LineRenderer batches so all callers receive pixel-based antialiasing.
}
