package vanita.client.mixin;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.util.render.chams.ChamsRenderTypes;

/**
 * Chams ExtraLayer off: a Chams fill or shine of a player leaves out the second skin layer (hat, jacket, sleeves,
 * pants). Each submit poses its model again (setupAnim) right before this, so the vanilla body, drawn from its own
 * submit, still gets its layers back.
 */
@Mixin(ModelFeatureRenderer.class)
public class MixinModelFeatureRenderer {

    @Inject(method = "prepareModel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void vanita$chamsExtraLayer(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
        if (!ChamsRenderTypes.hidesExtra(submit.renderType())) return;
        Model<?> model = submit.model();
        if (model instanceof PlayerModel player) {
            player.hat.visible = false;
            player.jacket.visible = false;
            player.leftSleeve.visible = false;
            player.rightSleeve.visible = false;
            player.leftPants.visible = false;
            player.rightPants.visible = false;
        }
    }
}
