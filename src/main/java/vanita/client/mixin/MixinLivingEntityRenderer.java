package vanita.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vanita.client.impl.util.render.chams.ChamsHolder;
import vanita.client.impl.util.render.chams.ChamsStyle;
import vanita.client.impl.util.render.chams.ChamsSubmit;

/** Chams on living entities: the body gets the Chams passes, and Model off hides the body and its layers. */
@Mixin(LivingEntityRenderer.class)
public abstract class MixinLivingEntityRenderer {

    @Shadow
    public abstract Identifier getTextureLocation(LivingEntityRenderState state);

    @Shadow
    protected abstract boolean shouldRenderLayers(LivingEntityRenderState state);

    /** The one body submission of submit(). */
    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V"))
    private void vanita$chamsBody(SubmitNodeCollector collector, Model model, Object state, PoseStack poseStack,
                                  RenderType renderType, int light, int overlay, int color, UvMapping uvMapping,
                                  int outlineColor) {
        ChamsStyle style = ((ChamsHolder) state).vanita$getChams();
        if (style == null || style.has(ChamsStyle.MODEL)) {
            collector.submitModel(model, state, poseStack, renderType, light, overlay, color, uvMapping, outlineColor);
        }
        if (style != null) {
            ChamsSubmit.submit(collector, model, state, poseStack,
                    getTextureLocation((LivingEntityRenderState) state), light, overlay, style);
        }
    }

    /** Model off: no armour, held items, cape, elytra or any other layer. */
    @Redirect(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;shouldRenderLayers(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)Z"))
    private boolean vanita$chamsLayers(LivingEntityRenderer<?, ?, ?> renderer, LivingEntityRenderState state) {
        ChamsStyle style = ((ChamsHolder) state).vanita$getChams();
        if (style != null && !style.has(ChamsStyle.MODEL)) return false;
        return shouldRenderLayers(state);
    }
}
