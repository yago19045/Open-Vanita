package vanita.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.gui.splash.VanitaMenus;

/** Minecraft's menus in the Vanita look: see {@link VanitaMenus}. */
@Mixin(Screen.class)
public abstract class MixinScreen {

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"))
    private void vanita$beginMenu(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        VanitaMenus.begin((Screen) (Object) this);
    }

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("RETURN"))
    private void vanita$endMenu(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        VanitaMenus.end();
    }

    @Inject(method = "extractPanorama", at = @At("HEAD"), cancellable = true)
    private void vanita$forest(GuiGraphicsExtractor graphics, float a, CallbackInfo ci) {
        if (!VanitaMenus.active()) return;
        Screen self = (Screen) (Object) this;
        VanitaMenus.forest(graphics, self.width, self.height);
        ci.cancel();
    }

    /** The forest stays sharp; over a world the blur stays. */
    @Inject(method = "extractBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void vanita$noBlurOverForest(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (VanitaMenus.active() && Minecraft.getInstance().level == null) ci.cancel();
    }

    @Inject(method = "extractMenuBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIII)V", at = @At("HEAD"), cancellable = true)
    private void vanita$menuBackground(GuiGraphicsExtractor graphics, int x, int y, int width, int height, CallbackInfo ci) {
        if (!VanitaMenus.active()) return;
        VanitaMenus.menuBackground(graphics, x, y, width, height);
        ci.cancel();
    }

    @Inject(method = "extractTransparentBackground", at = @At("HEAD"), cancellable = true)
    private void vanita$veil(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!VanitaMenus.active()) return;
        Screen self = (Screen) (Object) this;
        VanitaMenus.transparentBackground(graphics, self.width, self.height);
        ci.cancel();
    }
}
