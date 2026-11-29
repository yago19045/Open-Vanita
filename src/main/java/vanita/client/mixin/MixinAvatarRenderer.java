package vanita.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import vanita.client.impl.modules.categories.render.Animations;
import vanita.client.impl.modules.categories.render.Nametags;
import vanita.client.impl.util.render.shader.HandOutline;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AvatarRenderer.class)
public class MixinAvatarRenderer {

    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/Avatar;D)Z", at = @At("HEAD"), cancellable = true)
    private void vanita$hideVanillaNametag(Avatar entity, double distanceSq, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof Player && Nametags.replacesVanilla()) cir.setReturnValue(false);
    }

    /**
     * Shader Hands: the first-person arm. The 6-arg default forwards to the 8-arg overload with
     * (-1, 0), the last int being the outline colour; with Hands off this call is identical.
     */
    @Redirect(method = "renderHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Lnet/minecraft/client/model/geom/ModelPart;Z)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModelPart(Lnet/minecraft/client/model/geom/ModelPart;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IILnet/minecraft/client/renderer/texture/UvMapping;)V"))
    private void vanita$handOutline(SubmitNodeCollector collector, ModelPart part, PoseStack poseStack, RenderType renderType,
                                    int light, int overlay, UvMapping uvMapping) {
        collector.submitModelPart(part, poseStack, renderType, light, overlay, uvMapping, -1, HandOutline.outlineColor(0));
    }

    /**
     * Animations Player, on the extracted state so the model, shadow and outline all follow.
     * Static zeroes the walk cycle, attack swing and head look (yRot is relative to the body);
     * crouch, swim, elytra and item poses stay. The idle sway is in MixinHumanoidModel.
     */
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void vanita$animations(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
        state.scale *= Animations.playerScale();
        if (!Animations.playerStatic()) return;
        state.walkAnimationPos = 0f;
        state.walkAnimationSpeed = 0f;
        state.swingAnimation = 0f;
        state.xRot = 0f;
        state.yRot = 0f;
    }
}
