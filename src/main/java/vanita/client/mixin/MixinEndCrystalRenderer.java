package vanita.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EndCrystalRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vanita.client.impl.modules.categories.render.Animations;
import vanita.client.impl.util.render.chams.ChamsHolder;
import vanita.client.impl.util.render.chams.ChamsStyle;
import vanita.client.impl.util.render.chams.ChamsSubmit;

/**
 * Animations Crystal: size. Vanilla scales the model by 2 around the entity's feet.
 * Chams: the crystal model gets the Chams passes; Model off hides it, and the beam stays.
 */
@Mixin(EndCrystalRenderer.class)
public class MixinEndCrystalRenderer {

    @Redirect(method = "submit(Lnet/minecraft/client/renderer/entity/state/EndCrystalRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V", ordinal = 0))
    private void vanita$crystalScale(PoseStack poseStack, float x, float y, float z) {
        float scale = Animations.crystalScale();
        poseStack.scale(x * scale, y * scale, z * scale);
    }

    /**
     * The one model submission of submit(). In 26.3 it passes END_CRYSTAL_LOCATION itself, which is the texture
     * the Chams cuts with.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(method = "submit(Lnet/minecraft/client/renderer/entity/state/EndCrystalRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/resources/Identifier;III)V"))
    private void vanita$chamsCrystal(SubmitNodeCollector collector, Model model, Object state, PoseStack poseStack,
                                     Identifier texture, int light, int overlay, int outlineColor) {
        ChamsStyle style = ((ChamsHolder) state).vanita$getChams();
        if (style == null || style.has(ChamsStyle.MODEL)) {
            collector.submitModel(model, state, poseStack, texture, light, overlay, outlineColor);
        }
        if (style != null) {
            ChamsSubmit.submit(collector, model, state, poseStack, texture, light, overlay, style);
        }
    }
}
