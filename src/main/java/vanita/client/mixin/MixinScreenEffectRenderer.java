package vanita.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.render.NoRender;

@Mixin(ScreenEffectRenderer.class)
public class MixinScreenEffectRenderer {

    @Inject(method = "submitFire", at = @At("HEAD"), cancellable = true)
    private static void vanita$noFire(PoseStack pose, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo ci) {
        if (NoRender.hides(m -> m.fire)) ci.cancel();
    }

    @Inject(method = "submitWater", at = @At("HEAD"), cancellable = true)
    private static void vanita$noWater(PlayerRenderState.WaterOverlay overlay, PoseStack pose, SubmitNodeCollector collector, CallbackInfo ci) {
        if (NoRender.hides(m -> m.water)) ci.cancel();
    }

    /** The in-wall overlay: submit draws the view-blocking block's particle sprite with it. */
    @Inject(method = "submitBlockSprite", at = @At("HEAD"), cancellable = true)
    private static void vanita$noInWall(Identifier atlas, float u0, float u1, float v0, float v1, PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        if (NoRender.hides(m -> m.inWall)) ci.cancel();
    }

    @Inject(method = "renderItemActivationAnimation", at = @At("HEAD"), cancellable = true)
    private void vanita$noTotem(PlayerRenderState playerState, PoseStack pose, float partialTicks, SubmitNodeCollector collector, CallbackInfo ci) {
        if (NoRender.hides(m -> m.totem)) ci.cancel();
    }
}
