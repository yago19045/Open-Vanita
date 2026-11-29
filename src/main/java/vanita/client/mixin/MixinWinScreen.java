package vanita.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.WinScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.gui.splash.TitleScreenStyle;
import vanita.client.impl.gui.splash.VanitaMenus;

/** The credits roll over the night forest, under the Vanita moon instead of the Minecraft logo. */
@Mixin(WinScreen.class)
public abstract class MixinWinScreen {

    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void vanita$forest(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        if (!VanitaMenus.active()) return;
        Screen self = (Screen) (Object) this;
        VanitaMenus.forest(graphics, self.width, self.height);
        ci.cancel();
    }

    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/LogoRenderer;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IFI)V"))
    private void vanita$moon(LogoRenderer logo, GuiGraphicsExtractor graphics, int width, float alpha, int y) {
        if (!VanitaMenus.active()) {
            logo.extractRenderState(graphics, width, alpha, y);
            return;
        }
        TitleScreenStyle.moonAt(graphics, width / 2, y + 24, 48, alpha);
    }
}
