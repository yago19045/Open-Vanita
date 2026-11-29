package vanita.client.impl.util.render.chams;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

/** The Chams passes of one target, submitted right after its body, in the same pose. Client thread. */
public final class ChamsSubmit {
    /** Bodies go out at order 0; order 1 draws the model again through walls (XQZ), order 2 the Chams over both. */
    private static final int XQZ_ORDER = 1;
    private static final int ORDER = 2;

    private ChamsSubmit() {}

    /** XQZ, then Fill, then Shine; with Bloom, each also goes to ChamsBloom's order, which draws into the Bloom layer. The wireframe is only collected here. */
    public static void submit(SubmitNodeCollector collector, Model<?> model, Object state, PoseStack poseStack,
                              Identifier texture, int light, int overlay, ChamsStyle style) {
        if (style.has(ChamsStyle.MODEL) && style.has(ChamsStyle.XQZ) && style.opacity() > 0f) {
            submitPass(collector.order(XQZ_ORDER), model, state, poseStack, ChamsRenderTypes.xqz(texture),
                    light, overlay, style.xqzColor());
        }
        OrderedSubmitNodeCollector ordered = collector.order(ORDER);
        boolean bloom = style.has(ChamsStyle.BLOOM);
        if ((style.fill() >>> 24) != 0) {
            submitPass(ordered, model, state, poseStack, ChamsRenderTypes.fill(texture, style.flags(), false),
                    light, overlay, style.fill());
            if (bloom) {
                submitPass(collector.order(ChamsBloom.ORDER), model, state, poseStack, ChamsRenderTypes.fill(texture, style.flags(), true),
                        light, overlay, style.fill());
            }
        }
        if (style.has(ChamsStyle.SHINE) && (style.shine() >>> 24) != 0) {
            submitPass(ordered, model, state, poseStack, ChamsRenderTypes.shine(texture, style.flags(), false),
                    light, overlay, style.shine());
            if (bloom) {
                submitPass(collector.order(ChamsBloom.ORDER), model, state, poseStack, ChamsRenderTypes.shine(texture, style.flags(), true),
                        light, overlay, style.shine());
            }
        }
        if (style.lineWidth() > 0f && (style.line() >>> 24) != 0) {
            ChamsWireframe.collect(model, state, poseStack, style);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void submitPass(OrderedSubmitNodeCollector ordered, Model model, Object state, PoseStack poseStack,
                                   RenderType type, int light, int overlay, int color) {
        ordered.submitModel(model, state, poseStack, type, light, overlay, color, null, EntityRenderState.NO_OUTLINE);
    }
}
