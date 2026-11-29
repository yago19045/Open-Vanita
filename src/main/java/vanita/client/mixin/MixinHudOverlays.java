package vanita.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.render.NoRender;

/** NoRender's full-screen HUD overlays. */
@Mixin(Hud.class)
public class MixinHudOverlays {

    @Inject(method = "extractVignette", at = @At("HEAD"), cancellable = true)
    private void vanita$noVignette(GuiGraphicsExtractor graphics, Entity camera, CallbackInfo ci) {
        if (NoRender.hides(m -> m.vignette)) ci.cancel();
    }

    /** Camera overlays come from the equipped item; carved pumpkin's is textures/misc/pumpkinblur. */
    @Inject(method = "extractTextureOverlay", at = @At("HEAD"), cancellable = true)
    private void vanita$noPumpkin(GuiGraphicsExtractor graphics, Identifier texture, float alpha, CallbackInfo ci) {
        if (texture.getPath().contains("pumpkinblur") && NoRender.hides(m -> m.pumpkin)) ci.cancel();
    }

    @Inject(method = "extractPortalOverlay", at = @At("HEAD"), cancellable = true)
    private void vanita$noPortal(GuiGraphicsExtractor graphics, float intensity, CallbackInfo ci) {
        if (NoRender.hides(m -> m.portal)) ci.cancel();
    }

    @Inject(method = "extractConfusionOverlay", at = @At("HEAD"), cancellable = true)
    private void vanita$noNauseaOverlay(GuiGraphicsExtractor graphics, float intensity, CallbackInfo ci) {
        if (NoRender.hides(m -> m.nausea)) ci.cancel();
    }
}
