package vanita.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.gui.splash.TitleLayout;
import vanita.client.impl.gui.splash.TitleScreenStyle;
import vanita.client.impl.gui.splash.VanitaMenus;

/** In the Vanita-styled menus (title screen, alt manager, Minecraft's own) the buttons are drawn in its deep blue instead of the stone sprite. */
@Mixin(AbstractButton.class)
public abstract class MixinAbstractButton {

    /** A title screen button the menu theme lays out (tile, card, pill) is drawn whole by the theme. */
    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void vanita$themedTitleButton(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (VanitaMenus.active() && TitleLayout.draw(graphics, (AbstractButton) (Object) this)) ci.cancel();
    }

    @Inject(method = "extractDefaultSprite", at = @At("HEAD"), cancellable = true)
    private void vanita$titleButton(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!VanitaMenus.active()) return;
        AbstractButton button = (AbstractButton) (Object) this;
        TitleScreenStyle.button(graphics, button, button.getX(), button.getY(), button.getWidth(), button.getHeight(),
                button.isHoveredOrFocused(), button.active, button.getAlpha());
        ci.cancel();
    }
}
