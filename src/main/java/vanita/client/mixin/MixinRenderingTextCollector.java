package vanita.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.Font;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import vanita.client.impl.gui.splash.VanitaMenus;

/** Widget labels (buttons, scrolling text) in Minecraft's menus use the menu font. */
@Mixin(targets = "net.minecraft.client.gui.GuiGraphicsExtractor$RenderingTextCollector")
public abstract class MixinRenderingTextCollector {

    @ModifyExpressionValue(method = {
            "accept(Lnet/minecraft/client/gui/TextAlignment;IILnet/minecraft/client/gui/ActiveTextCollector$Parameters;Lnet/minecraft/util/FormattedCharSequence;)V",
            "acceptScrolling"
    }, at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;font:Lnet/minecraft/client/gui/Font;"))
    private Font vanita$menuFont(Font font) {
        return VanitaMenus.font(font);
    }
}
